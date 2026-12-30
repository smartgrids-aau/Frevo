package frevo.report;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import frevo.core.Evolution;
import frevo.core.Problem;
import frevo.core.Representation;
import frevo.core.Results;
import frevo.core.SingleProblem;
import frevo.core.Trial;

/**
 * Statistics over the runs of an experiment, and over the variants of a
 * sweep: how good the final result is on average, how much it varies, how
 * fast it was reached. The four views follow the evaluation in Stella
 * Pavlovic's thesis: effort, convergence, peak performance, stability.
 */
public final class Summary {

    private Summary() {
    }

    /** The runs of one experiment (one variant of a sweep). */
    public static final class Group {
        public final String label;
        /** Name of the sub-directory the runs are in; empty for runs directly in the results directory. */
        public final String variant;
        public final List<Results.Run> runs;
        /** Best fitness of the last generation, one value per run. */
        public final double[] finals;
        /** Mean and standard deviation of the best fitness per generation; runs that ended early count with their last value. */
        public final double[] meanCurve, deviationCurve;
        /** Lowest and highest best fitness among the runs, per generation. */
        public final double[] minCurve, maxCurve;
        public final double mean, deviation, median, min, max;
        /** Share of runs that reached the problem's maximum fitness; NaN if the problem has none. */
        public final double solved;
        /** Mean number of evaluations until a run was solved (solved runs only); NaN if none was. */
        public final double evaluationsToSolve;
        public final double meanEvaluations, meanSeconds;
        /**
         * Fitness of each run's final best candidate on fresh conditions, averaged over many trials; null until
         * {@link Summary#retest} was called, and for games.
         */
        public double[] retests;
        /** The same at the checkpoints along the way: generations, and per run the score of the champion of each. */
        public int[] retestGenerations;
        public double[][] retestCurve;

        Group(String label, String variant, List<Results.Run> runs) {
            this.label = label;
            this.variant = variant;
            this.runs = runs;
            int n = runs.size(), length = 0;
            for (Results.Run r : runs)
                length = Math.max(length, r.rows().size());
            double[][] curves = new double[n][length];
            finals = new double[n];
            double evaluations = 0, seconds = 0, toSolve = 0;
            int solvedRuns = 0;
            Problem problem = runs.get(0).experiment().newProblem();
            for (int i = 0; i < n; i++) {
                Results.Run r = runs.get(i);
                double[] best = r.column(r.columns().get(3)); // the first population's best
                for (int g = 0; g < length; g++)
                    curves[i][g] = best[Math.min(g, best.length - 1)];
                finals[i] = best[best.length - 1];
                double[] last = r.rows().get(r.rows().size() - 1);
                evaluations += last[1];
                seconds += last[2];
                if (finals[i] >= problem.maxFitness()) {
                    solvedRuns++;
                    toSolve += last[1];
                }
            }
            meanCurve = new double[length];
            deviationCurve = new double[length];
            minCurve = new double[length];
            maxCurve = new double[length];
            for (int g = 0; g < length; g++) {
                double[] column = new double[n];
                for (int i = 0; i < n; i++)
                    column[i] = curves[i][g];
                meanCurve[g] = mean(column);
                deviationCurve[g] = deviation(column);
                minCurve[g] = Arrays.stream(column).min().getAsDouble();
                maxCurve[g] = Arrays.stream(column).max().getAsDouble();
            }
            mean = mean(finals);
            deviation = deviation(finals);
            double[] sorted = finals.clone();
            Arrays.sort(sorted);
            median = n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2;
            min = sorted[0];
            max = sorted[n - 1];
            solved = Double.isInfinite(problem.maxFitness()) ? Double.NaN : solvedRuns / (double) n;
            evaluationsToSolve = solvedRuns == 0 ? Double.NaN : toSolve / solvedRuns;
            meanEvaluations = evaluations / n;
            meanSeconds = seconds / n;
        }
    }

    public static double mean(double[] values) {
        double sum = 0;
        for (double v : values)
            sum += v;
        return sum / values.length;
    }

    public static double deviation(double[] values) {
        double m = mean(values), squares = 0;
        for (double v : values)
            squares += (v - m) * (v - m);
        return Math.sqrt(squares / values.length);
    }

    /**
     * Reads all runs below a results directory. Runs directly in the
     * directory form one group; every sub-directory with runs forms another,
     * labelled with its name.
     */
    public static List<Group> load(Path directory) throws IOException {
        List<Group> groups = new ArrayList<>();
        List<Path> folders = new ArrayList<>();
        folders.add(directory);
        try (Stream<Path> children = Files.list(directory)) {
            children.filter(Files::isDirectory).sorted().forEach(folders::add);
        }
        for (Path folder : folders) {
            List<Results.Run> runs = new ArrayList<>();
            List<Path> files;
            try (Stream<Path> list = Files.list(folder)) {
                files = list.filter(f -> f.getFileName().toString().matches("run-\\d+\\.json")).sorted().toList();
            }
            for (Path file : files)
                runs.add(Results.load(file));
            if (!runs.isEmpty())
                groups.add(new Group(folder.equals(directory) ? directory.getFileName().toString()
                        : folder.getFileName().toString(), folder.equals(directory) ? "" : folder.getFileName()
                                .toString(), runs));
        }
        if (groups.isEmpty())
            throw new IllegalArgumentException("No run-*.json files in " + directory + " or its sub-directories");
        return groups;
    }

    /**
     * Tests the final best candidate of every run on {@code trials} conditions
     * that the run has not seen, and stores the mean per run in
     * {@link Group#retests}. On noisy problems the final best of a run is
     * partly luck (it was picked for scoring best on this generation's
     * conditions); this is the number to compare methods by. Groups of games
     * are left alone.
     */
    public static void retest(List<Group> groups, int trials) {
        retest(groups, trials, true);
    }

    /** @param alongTheWay also test the champions at the checkpoints, which takes up to thirteen times as long */
    public static void retest(List<Group> groups, int trials, boolean alongTheWay) {
        for (Group g : groups) {
            if (!(g.runs.get(0).experiment().newProblem() instanceof SingleProblem))
                continue;
            java.util.TreeSet<Integer> checkpoints = new java.util.TreeSet<>();
            for (Results.Run run : alongTheWay ? g.runs : List.<Results.Run>of())
                for (Results.Candidate c : run.champions())
                    if (c.generation() % Evolution.CHECKPOINT == 0 && c.generation() > 0)
                        checkpoints.add(c.generation());
            int[] every = checkpoints.stream().mapToInt(Integer::intValue).toArray();
            // Testing a champion costs trials x one simulation: at most twelve checkpoints, spread evenly.
            int[] generations = every.length <= 12 ? every : new int[12];
            for (int k = 0; generations != every && k < 12; k++)
                generations[k] = every[(int) Math.round(k * (every.length - 1) / 11.0)];
            double[] scores = new double[g.runs.size()];
            double[][] curve = new double[g.runs.size()][generations.length];
            java.util.stream.IntStream.range(0, scores.length).parallel().forEach(i -> {
                Results.Run run = g.runs.get(i);
                scores[i] = score(run, run.best("").representation(), trials);
                double last = scores[i];
                for (int k = generations.length - 1; k >= 0; k--) { // a run that ended earlier keeps its final result
                    Results.Candidate at = null;
                    for (Results.Candidate c : run.champions())
                        if (c.generation() == generations[k] && c.population().equals(run.populations().keySet().iterator().next()))
                            at = c;
                    curve[i][k] = at == null ? last : score(run, at.representation(), trials);
                    last = curve[i][k];
                }
            });
            g.retests = scores;
            g.retestGenerations = generations;
            g.retestCurve = curve;
        }
    }

    private static double score(Results.Run run, Representation candidate, int trials) {
        double sum = 0;
        for (int t = 0; t < trials; t++)
            sum += ((SingleProblem) run.experiment().newProblem()).evaluate(candidate.copy(), new Trial(RETEST_SEED + t));
        return sum / trials;
    }

    /**
     * The tested quality at the checkpoints as a Markdown table (mean over the runs, one line per group), or an
     * empty string if there is nothing to show.
     */
    public static String retestCurves(List<Group> groups) {
        List<Group> shown = groups.stream().filter(g -> g.retestCurve != null && g.retestGenerations.length > 0).toList();
        if (shown.isEmpty())
            return "";
        int[] all = shown.get(0).retestGenerations;
        for (Group g : shown)
            if (g.retestGenerations.length > all.length)
                all = g.retestGenerations;
        List<Integer> columns = new ArrayList<>();
        int stride = Math.max(1, (int) Math.ceil(all.length / 8.0));
        for (int k = stride - 1; k < all.length; k += stride)
            columns.add(k);
        if (columns.isEmpty() || columns.get(columns.size() - 1) != all.length - 1)
            columns.add(all.length - 1);
        StringBuilder out = new StringBuilder("| variant |");
        for (int k : columns)
            out.append(" gen ").append(all[k]).append(" |");
        out.append("\n|---|").append("---|".repeat(columns.size())).append('\n');
        for (Group g : shown) {
            out.append("| ").append(g.label).append(" |");
            for (int k : columns) {
                double sum = 0;
                for (double[] run : g.retestCurve)
                    sum += run[Math.min(k, run.length - 1)];
                out.append(' ').append(number(sum / g.retestCurve.length)).append(" |");
            }
            out.append('\n');
        }
        return out.toString();
    }

    private static final long RETEST_SEED = 0x7E57_0000_0000L;

    /** The comparison as a Markdown table, one line per group. */
    public static String table(List<Group> groups) {
        boolean solvable = groups.stream().anyMatch(g -> !Double.isNaN(g.solved));
        boolean retested = groups.stream().anyMatch(g -> g.retests != null);
        StringBuilder out = new StringBuilder("| variant | runs | final best: mean | deviation | median | worst | best |"
                + (solvable ? " solved | evaluations to solve |" : "") + (retested ? " retest: mean | deviation |" : "")
                + " evaluations | seconds per run |\n");
        out.append("|---|---|---|---|---|---|---|").append(solvable ? "---|---|" : "").append(retested ? "---|---|" : "")
                .append("---|---|\n");
        for (Group g : groups) {
            out.append(String.format("| %s | %d | %s | %s | %s | %s | %s |", g.label, g.runs.size(), number(g.mean),
                    number(g.deviation), number(g.median), number(g.min), number(g.max)));
            if (solvable)
                out.append(String.format(" %s | %s |", Double.isNaN(g.solved) ? "" : Math.round(g.solved * g.runs
                        .size()) + " of " + g.runs.size(), Double.isNaN(g.evaluationsToSolve) ? "–" : String.format(
                                "%,.0f", g.evaluationsToSolve)));
            if (retested)
                out.append(g.retests == null ? " | |" : String.format(" %s | %s |", number(mean(g.retests)),
                        number(deviation(g.retests))));
            out.append(String.format(" %,.0f | %.1f |%n", g.meanEvaluations, g.meanSeconds));
        }
        return out.toString();
    }

    static String number(double v) {
        if (v == 0 || Double.isNaN(v))
            return v == 0 ? "0" : "–";
        double a = Math.abs(v);
        return a >= 1000 || a < 0.001 ? String.format("%.3g", v) : String.format(a >= 100 ? "%.1f" : a >= 1 ? "%.3f"
                : "%.4f", v);
    }
}
