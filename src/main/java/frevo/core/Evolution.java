package frevo.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * One run of an experiment: the services a {@link Method} and a
 * {@link Ranking} work with, and the record of what happened.
 *
 * <p>Everything random derives from the seed of the run, so a run with the
 * same experiment and seed gives the same result, no matter how many threads
 * evaluate.
 */
public final class Evolution {

    /** Gets told after every generation; used for progress output and live charts. */
    public interface Listener {
        void generation(Evolution evolution, Generation generation);
    }

    /** Statistics of one population in one generation. */
    public record Stats(double best, double mean, double deviation, double diversity) {
    }

    /** What happened in one generation; one {@link Stats} per population, keyed by population name. */
    public record Generation(int number, long evaluations, double seconds, Map<String, Stats> populations,
            Map<String, Double> extras) {
        /** Best fitness of the (first) population. */
        public double best() {
            return populations.values().iterator().next().best();
        }
    }

    /** The best candidate of a population at some generation. */
    public record Champion(String population, int generation, Representation candidate) {
    }

    private static final int MAX_CHAMPIONS = 200;

    private final Experiment experiment;
    private final int run;
    private final long seed;
    private final Random random;
    private final Problem problem;
    private final Representation prototype;
    private final Method method;
    private final Ranking ranking;
    private final ExecutorService pool;
    private final List<Listener> listeners = new ArrayList<>();

    private final List<Generation> history = new ArrayList<>();
    private final List<Champion> champions = new ArrayList<>();
    private Map<String, List<Representation>> populations = new LinkedHashMap<>();
    private int generation;
    private long evaluations;
    private long started;
    private volatile boolean stopRequested;
    private volatile boolean paused;

    Evolution(Experiment experiment, int run, int threadsOverride) {
        this.experiment = experiment;
        this.run = run;
        this.seed = experiment.seed + run;
        this.random = new Random(mix(seed, 0x5EED));
        this.problem = experiment.newProblem();
        this.prototype = experiment.newRepresentation();
        this.method = experiment.newMethod();
        this.ranking = experiment.newRanking();
        int threads = threadsOverride > 0 ? threadsOverride
                : experiment.threads > 0 ? experiment.threads : Runtime.getRuntime().availableProcessors();
        this.pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "frevo-evaluation");
            t.setDaemon(true);
            return t;
        });
    }

    void execute() {
        String reason = method.unsupported(problem, prototype);
        if (reason == null && needsRanking())
            reason = ranking.unsupported(problem);
        if (reason != null)
            throw new IllegalArgumentException("This combination does not work: " + reason + ".");
        started = System.nanoTime();
        try {
            method.run(this);
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean needsRanking() {
        return !(problem instanceof GameProblem game && game.roles() != null);
    }

    // ------------------------------------------------- services for methods

    /** The method's source of randomness. */
    public Random random() {
        return random;
    }

    /** A new random candidate. */
    public Representation create() {
        Representation r = prototype.blank();
        r.init(problem.inputs(), problem.outputs(), random);
        return r;
    }

    /** A list of new random candidates. */
    public List<Representation> create(int count) {
        List<Representation> population = new ArrayList<>(count);
        for (int i = 0; i < count; i++)
            population.add(create());
        return population;
    }

    /** Has the ranking assign a fitness to every candidate, then sorts the list, best first. */
    public void evaluate(List<Representation> population) {
        ranking.rank(population, this);
        sort(population);
    }

    /** Sorts candidates by fitness, best first; unevaluated candidates go last. */
    public static void sort(List<Representation> population) {
        population.sort(Comparator.comparingDouble((Representation r) -> r.isEvaluated() ? r.fitness()
                : Double.NEGATIVE_INFINITY).reversed());
    }

    /**
     * Ends a generation: records statistics, informs listeners, and decides
     * whether the run goes on.
     *
     * @param population the evaluated population, best first
     * @return false if the method should stop now
     */
    public boolean next(List<Representation> population) {
        Map<String, List<Representation>> one = new LinkedHashMap<>();
        one.put("", population);
        return next(one);
    }

    /**
     * Like {@link #next(List)} for methods with several populations. The map
     * goes from population name (e.g. "prey") to its candidates, best first.
     * Populations that were not evaluated in this generation are reported
     * with their latest values.
     */
    public boolean next(Map<String, List<Representation>> current) {
        populations = new LinkedHashMap<>(current);
        Map<String, Stats> stats = new LinkedHashMap<>();
        boolean solved = false;
        for (Map.Entry<String, List<Representation>> e : current.entrySet()) {
            Stats s = statistics(e.getValue());
            stats.put(e.getKey(), s);
            solved |= current.size() == 1 && s.best() >= problem.maxFitness();
            Representation best = e.getValue().get(0);
            if (best.isEvaluated())
                rememberChampion(e.getKey(), best);
        }
        Generation g = new Generation(generation, evaluations, (System.nanoTime() - started) / 1e9, stats, extras);
        extras = new LinkedHashMap<>();
        history.add(g);
        for (Listener l : listeners)
            l.generation(this, g);
        generation++;
        synchronized (this) {
            while (paused && !stopRequested) {
                try {
                    wait();
                } catch (InterruptedException e) {
                    stopRequested = true;
                }
            }
        }
        return !stopRequested && !solved && generation < method.generations
                && (experiment.budget <= 0 || evaluations < experiment.budget);
    }

    private static Stats statistics(List<Representation> population) {
        double best = Double.NEGATIVE_INFINITY, sum = 0, squares = 0, distance = 0;
        int n = 0;
        Representation first = population.get(0);
        for (Representation r : population) {
            distance += first.distance(r);
            if (!r.isEvaluated())
                continue;
            best = Math.max(best, r.fitness());
            sum += r.fitness();
            squares += r.fitness() * r.fitness();
            n++;
        }
        if (n == 0)
            return new Stats(Double.NaN, Double.NaN, Double.NaN, distance / population.size());
        double mean = sum / n;
        return new Stats(best, mean, Math.sqrt(Math.max(0, squares / n - mean * mean)), distance / population.size());
    }

    /** The best candidate of every population is kept at generations divisible by this, so that progress can be measured later. */
    public static final int CHECKPOINT = 50;

    private void rememberChampion(String population, Representation best) {
        boolean checkpoint = generation % CHECKPOINT == 0;
        for (int i = champions.size() - 1; i >= 0; i--) {
            Champion c = champions.get(i);
            if (!c.population().equals(population))
                continue;
            if (c.candidate().fitness() == best.fitness() && c.candidate().distance(best) == 0 && !checkpoint)
                return; // still the same one
            break;
        }
        champions.add(new Champion(population, generation, best.copy()));
        if (champions.size() > MAX_CHAMPIONS) // thin out the older half, but keep the checkpoints
            for (int i = champions.size() / 2 - 1; i > 0; i -= 2)
                if (champions.get(i).generation() % CHECKPOINT != 0)
                    champions.remove(i);
    }

    // ------------------------------------- services for rankings and methods

    /** A problem instance for one evaluation. Every evaluation gets its own, so problems may keep state in fields. */
    public Problem newProblem() {
        Problem p = (Problem) Components.newInstance(problem.getClass());
        Components.copySettings(problem, p);
        return p;
    }

    /** The configured problem, for questions about it. Do not run evaluations on it. */
    public Problem problem() {
        return problem;
    }

    /**
     * A trial for an evaluation in the current generation. Trials with the
     * same salt see the same random numbers, so candidates compared within a
     * generation can be given identical conditions; conditions change from
     * generation to generation.
     */
    public Trial trial(long salt) {
        return new Trial(mix(mix(seed, generation), salt));
    }

    /** Runs the tasks on the evaluation threads and returns their results in order. */
    public <T> List<T> parallel(List<? extends Callable<T>> tasks) {
        List<Future<T>> futures = new ArrayList<>(tasks.size());
        for (Callable<T> task : tasks)
            futures.add(pool.submit(task));
        List<T> results = new ArrayList<>(tasks.size());
        try {
            for (Future<T> f : futures)
                results.add(f.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Evaluation interrupted", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException r)
                throw r;
            throw new IllegalStateException("Evaluation failed", e.getCause());
        }
        return results;
    }

    private Map<String, Double> extras = new LinkedHashMap<>();

    /**
     * Adds a number to the statistics of the generation that ends with the next call of {@link #next}, for
     * instance the mutation rate a method has adapted. It becomes a column of the result.
     */
    public void record(String name, double value) {
        extras.put(name, value);
    }

    /** Tells the run how many simulations were just carried out, for the statistics. */
    public void countEvaluations(long count) {
        evaluations += count;
    }

    // ---------------------------------------------------------------- control

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    /** Ends the run after the current generation. */
    public void stop() {
        stopRequested = true;
        resume();
    }

    /** Holds the run after the current generation until {@link #resume()}. */
    public void pause() {
        paused = true;
    }

    public synchronized void resume() {
        paused = false;
        notifyAll();
    }

    // ---------------------------------------------------------------- results

    public Experiment experiment() {
        return experiment;
    }

    /** Index of this run within the experiment, starting at 0. */
    public int run() {
        return run;
    }

    public long seed() {
        return seed;
    }

    /** Number of the generation that is currently being worked on, starting at 0. */
    public int generation() {
        return generation;
    }

    /** Generations the method was asked to run. */
    public int plannedGenerations() {
        return method.generations;
    }

    public List<Generation> history() {
        return history;
    }

    public List<Champion> champions() {
        return champions;
    }

    /** The populations as of the last finished generation, best candidates first. */
    public Map<String, List<Representation>> populations() {
        return populations;
    }

    /** The best candidate of the (first) population of the last generation. */
    public Representation best() {
        return populations.values().iterator().next().get(0);
    }

    /** Combines numbers into a well-scrambled seed (SplitMix64 finaliser). */
    static long mix(long a, long b) {
        long z = a * 0x9E3779B97F4A7C15L + b + 0x632BE59BD9B4E019L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
