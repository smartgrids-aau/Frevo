package frevo.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stores finished runs as JSON files, reads them back, and replays stored
 * candidates.
 *
 * <p>A result file holds the complete experiment, the statistics of every
 * generation, the champions found along the way and the final populations,
 * so nothing else is needed to analyse, replay or export a run.
 */
public final class Results {

    private Results() {
    }

    /** A stored candidate. */
    public record Candidate(String population, int generation, double fitness, Representation representation) {
    }

    /** A run read back from a file. */
    public record Run(Experiment experiment, int run, long seed, List<String> columns, List<double[]> rows,
            List<Candidate> champions, Map<String, List<Candidate>> populations) {

        /** The values of one statistics column over the generations, e.g. "best". */
        public double[] column(String name) {
            int index = columns.indexOf(name);
            if (index < 0)
                throw new IllegalArgumentException("No column '" + name + "'. Available: " + columns);
            double[] values = new double[rows.size()];
            for (int i = 0; i < values.length; i++)
                values[i] = rows.get(i)[index];
            return values;
        }

        /** The best candidate of the final generation of a population ("" for the only one). */
        public Candidate best(String population) {
            List<Candidate> candidates = populations.get(population);
            if (candidates == null || candidates.isEmpty())
                throw new IllegalArgumentException("No population '" + population + "'. Available: "
                        + populations.keySet());
            return candidates.get(0);
        }
    }

    // ------------------------------------------------------------------ save

    /** The run as JSON data. */
    public static Map<String, Object> describe(Evolution evolution) {
        Problem problem = evolution.problem();
        List<String> columns = new ArrayList<>(List.of("generation", "evaluations", "seconds"));
        List<Object> rows = new ArrayList<>();
        List<String> extraNames = new ArrayList<>(); // numbers a method added to its statistics
        if (!evolution.history().isEmpty())
            extraNames.addAll(evolution.history().get(evolution.history().size() - 1).extras().keySet());
        for (Evolution.Generation g : evolution.history()) {
            double[] row = new double[3 + 4 * g.populations().size() + extraNames.size()];
            row[0] = g.number();
            row[1] = g.evaluations();
            row[2] = Math.round(g.seconds() * 1000) / 1000.0;
            int i = 3;
            for (Map.Entry<String, Evolution.Stats> e : g.populations().entrySet()) {
                if (rows.isEmpty()) {
                    String prefix = e.getKey().isEmpty() ? "" : e.getKey() + ".";
                    columns.addAll(List.of(prefix + "best", prefix + "mean", prefix + "deviation", prefix + "diversity"));
                }
                row[i++] = e.getValue().best();
                row[i++] = e.getValue().mean();
                row[i++] = e.getValue().deviation();
                row[i++] = e.getValue().diversity();
            }
            if (rows.isEmpty())
                columns.addAll(extraNames);
            for (String name : extraNames)
                row[i++] = g.extras().getOrDefault(name, Double.NaN);
            rows.add(row);
        }
        List<Object> champions = new ArrayList<>();
        for (Evolution.Champion c : evolution.champions())
            champions.add(Json.object("population", c.population(), "generation", c.generation(), "fitness",
                    c.candidate().fitness(), "genome", c.candidate().save()));
        Map<String, Object> populations = new LinkedHashMap<>();
        for (Map.Entry<String, List<Representation>> e : evolution.populations().entrySet()) {
            List<Object> members = new ArrayList<>();
            for (Representation r : e.getValue())
                members.add(Json.object("fitness", r.fitness(), "genome", r.save()));
            populations.put(e.getKey(), members);
        }
        return Json.object("format", "frevo-result-2", "experiment", evolution.experiment().describe(), "run",
                evolution.run(), "seed", evolution.seed(), "interface",
                Json.object("inputs", problem.inputs(), "outputs", problem.outputs(), "inputNames",
                        List.of(problem.inputNames()), "outputNames", List.of(problem.outputNames())),
                "statistics", Json.object("columns", columns, "rows", rows), "champions", champions, "populations",
                populations);
    }

    /** Writes the run to a JSON file, creating directories as needed. */
    public static void save(Evolution evolution, Path file) throws IOException {
        if (file.getParent() != null)
            Files.createDirectories(file.getParent());
        Files.writeString(file, Json.pretty(describe(evolution)));
    }

    // ------------------------------------------------------------------ load

    public static Run load(Path file) throws IOException {
        return read(Json.read(Files.readString(file)));
    }

    /** Rebuilds a run from {@link #describe} data. */
    public static Run read(Object json) {
        Map<String, Object> data = Json.map(json);
        if (!"frevo-result-2".equals(data.get("format")))
            throw new IllegalArgumentException("Not a FREVO result file (format: " + data.get("format") + ")");
        Experiment experiment = Experiment.from(Json.map(data.get("experiment")));
        Map<String, Object> io = Json.map(data.get("interface"));
        int inputs = (int) Json.number(io.get("inputs")), outputs = (int) Json.number(io.get("outputs"));

        Map<String, Object> statistics = Json.map(data.get("statistics"));
        List<String> columns = new ArrayList<>();
        for (Object c : Json.list(statistics.get("columns")))
            columns.add((String) c);
        List<double[]> rows = new ArrayList<>();
        for (Object row : Json.list(statistics.get("rows")))
            rows.add(Json.doubles(row));

        List<Candidate> champions = new ArrayList<>();
        for (Object o : Json.list(data.get("champions"))) {
            Map<String, Object> c = Json.map(o);
            champions.add(candidate(experiment, inputs, outputs, (String) c.get("population"),
                    (int) Json.number(c.get("generation")), c));
        }
        int last = rows.isEmpty() ? 0 : (int) rows.get(rows.size() - 1)[0];
        Map<String, List<Candidate>> populations = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : Json.map(data.get("populations")).entrySet()) {
            List<Candidate> members = new ArrayList<>();
            for (Object o : Json.list(e.getValue()))
                members.add(candidate(experiment, inputs, outputs, e.getKey(), last, Json.map(o)));
            populations.put(e.getKey(), members);
        }
        return new Run(experiment, (int) Json.number(data.get("run")), (long) Json.number(data.get("seed")), columns,
                rows, champions, populations);
    }

    private static Candidate candidate(Experiment experiment, int inputs, int outputs, String population,
            int generation, Map<String, Object> data) {
        Representation r = experiment.newRepresentation();
        r.restore(inputs, outputs, data.get("genome"));
        double fitness = Json.number(data.get("fitness"));
        r.setFitness(fitness);
        return new Candidate(population, generation, fitness, r);
    }

    // ---------------------------------------------------------------- replay

    /** The outcome of a replay: the recorded pictures and the scores. */
    public record Replay(Trial trial, double[] scores) {
    }

    /**
     * Runs the problem once more with stored candidates and records it.
     *
     * @param controllers one controller for a {@link SingleProblem}; one per
     *                    player for a {@link GameProblem}
     * @param seed        decides the random conditions of the replay
     */
    public static Replay replay(Experiment experiment, List<? extends Controller> controllers, long seed) {
        Problem problem = experiment.newProblem();
        Trial trial = new Trial(seed, true);
        if (problem instanceof SingleProblem single) {
            double fitness = single.evaluate(controllers.get(0).copy(), trial);
            return new Replay(trial, new double[] { fitness });
        }
        GameProblem game = (GameProblem) problem;
        if (controllers.size() != game.players())
            throw new IllegalArgumentException(problem.getClass().getSimpleName() + " needs " + game.players()
                    + " controllers, " + controllers.size() + " given");
        Controller[] players = new Controller[game.players()];
        for (int i = 0; i < players.length; i++)
            players[i] = controllers.get(i).copy();
        return new Replay(trial, game.play(players, trial));
    }

    /**
     * Replays a stored candidate. In a game it meets the best final
     * candidates: of its own population if the game is symmetric, of the
     * other populations if the sides differ.
     */
    public static Replay replay(Run run, Candidate candidate, long seed) {
        return replay(run.experiment(), players(run, candidate), seed);
    }

    /** The controllers of a replay of a stored candidate: itself and, in a game, the ones it meets. */
    public static List<Controller> players(Run run, Candidate candidate) {
        Problem problem = run.experiment().newProblem();
        if (problem instanceof SingleProblem)
            return List.of(candidate.representation());
        GameProblem game = (GameProblem) problem;
        List<Controller> players = new ArrayList<>();
        String[] roles = game.roles();
        for (int i = 0; i < game.players(); i++) {
            if (roles == null)
                players.add(i == 0 ? candidate.representation() : run.best(candidate.population()).representation());
            else
                players.add(roles[i].equals(candidate.population()) ? candidate.representation()
                        : run.best(roles[i]).representation());
        }
        return players;
    }

    /** The pictures of a replay as JSON data for the player in the browser. */
    public static Map<String, Object> describe(Replay replay) {
        List<Object> frames = new ArrayList<>();
        for (Scene s : replay.trial().frames())
            frames.add(s.save());
        return Json.object("scores", replay.scores(), "notes", new LinkedHashMap<String, Object>(replay.trial()
                .notes()), "framesPerSecond", replay.trial().framesPerSecond(), "frames", frames);
    }
}
