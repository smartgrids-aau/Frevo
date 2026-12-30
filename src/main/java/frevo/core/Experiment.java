package frevo.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import frevo.core.Components.Kind;

/**
 * What to run: one problem, one representation, one method and one ranking
 * with their settings, plus how often and with which seed. An experiment is
 * stored as a small text file of {@code key = value} lines:
 *
 * <pre>
 * # balance a pole with a spiking network
 * problem               = InvertedPendulum
 * representation        = SpikingNet
 * representation.hidden = 5
 * method                = GA
 * method.generations    = 400
 * runs                  = 10
 * seed                  = 1
 * </pre>
 *
 * Only {@code problem} is required. Settings that are left out keep the
 * defaults of the component.
 */
public final class Experiment {

    /** Name of the experiment; results are stored under it. */
    public String name = "experiment";
    /** Number of independent runs. Run i uses seed + i. */
    public int runs = 1;
    /** Seed of the first run. */
    public long seed = 1;
    /** Threads used for evaluation; 0 means one per processor. */
    public int threads = 0;
    /** Evaluations after which a run stops, whatever the method's generations say; 0 for no limit. */
    public long budget = 0;

    private final Map<Kind, String> components = new EnumMap<>(Kind.class);
    private final Map<Kind, Map<String, String>> settings = new EnumMap<>(Kind.class);

    public Experiment() {
        for (Kind k : Kind.values())
            settings.put(k, new LinkedHashMap<>());
        components.put(Kind.REPRESENTATION, "FeedForwardNet");
        components.put(Kind.METHOD, "GA");
    }

    // ------------------------------------------------------------- text form

    /** Reads an experiment file. The file name (without extension) becomes the name unless the file sets one. */
    public static Experiment load(Path file) throws IOException {
        Experiment e = new Experiment();
        String fileName = file.getFileName().toString();
        e.name = fileName.contains(".") ? fileName.substring(0, fileName.lastIndexOf('.')) : fileName;
        e.apply(Files.readString(file), file.toString());
        return e;
    }

    /** Reads experiment text. */
    public static Experiment parse(String text) {
        Experiment e = new Experiment();
        e.apply(text, "experiment");
        return e;
    }

    private void apply(String text, String source) {
        int lineNumber = 0;
        for (String line : text.split("\n")) {
            lineNumber++;
            int comment = line.indexOf('#');
            if (comment >= 0)
                line = line.substring(0, comment);
            line = line.trim();
            if (line.isEmpty())
                continue;
            int equals = line.indexOf('=');
            if (equals < 0)
                throw new IllegalArgumentException(source + ", line " + lineNumber + ": expected 'key = value'");
            try {
                set(line.substring(0, equals).trim(), line.substring(equals + 1).trim());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException(source + ", line " + lineNumber + ": " + ex.getMessage());
            }
        }
    }

    /**
     * Sets one entry: {@code problem}, {@code method.generations},
     * {@code runs}, ... Component settings are checked when the component is
     * created.
     */
    public Experiment set(String key, String value) {
        String lower = key.toLowerCase();
        switch (lower) {
            case "name" -> name = value;
            case "runs" -> runs = positive(key, value);
            case "seed" -> seed = whole(key, value);
            case "threads" -> threads = (int) whole(key, value);
            case "budget" -> budget = whole(key, value);
            default -> {
                int dot = lower.indexOf('.');
                Kind kind = kind(dot < 0 ? lower : lower.substring(0, dot));
                if (kind == null)
                    throw new IllegalArgumentException("unknown key '" + key
                            + "' (expected name, runs, seed, threads, budget, problem, representation, method, ranking or <component>.<setting>)");
                if (dot < 0) {
                    if (!value.equalsIgnoreCase(components.get(kind)))
                        settings.get(kind).clear(); // settings belong to the component they were written for
                    components.put(kind, value);
                } else {
                    settings.get(kind).put(key.substring(dot + 1), value);
                }
            }
        }
        return this;
    }

    private static long whole(String key, String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " must be a whole number, not '" + value + "'");
        }
    }

    private static int positive(String key, String value) {
        int n = (int) whole(key, value);
        if (n < 1)
            throw new IllegalArgumentException(key + " must be at least 1");
        return n;
    }

    private static Kind kind(String key) {
        for (Kind k : Kind.values())
            if (k.key().equals(key))
                return k;
        return null;
    }

    /**
     * The complete experiment as text, with every setting spelled out
     * (defaults included), so that a stored result documents exactly what was
     * run.
     */
    public String format() {
        StringBuilder out = new StringBuilder();
        out.append("name = ").append(name).append('\n');
        out.append("runs = ").append(runs).append('\n');
        out.append("seed = ").append(seed).append('\n');
        out.append("threads = ").append(threads).append('\n');
        out.append("budget = ").append(budget).append('\n');
        for (Kind k : Kind.values()) {
            if (k == Kind.RANKING && !usesRanking())
                continue;
            Object component = create(k);
            out.append('\n').append(k.key()).append(" = ").append(Components.nameOf(component)).append('\n');
            for (Map.Entry<String, String> s : Components.settings(component).entrySet())
                out.append(k.key()).append('.').append(s.getKey()).append(" = ").append(s.getValue()).append('\n');
        }
        return out.toString();
    }

    /** The complete experiment as nested data, for result files and the workbench. */
    public Map<String, Object> describe() {
        Map<String, Object> data = Json.object("name", name, "runs", runs, "seed", seed, "threads", threads, "budget", budget);
        for (Kind k : Kind.values()) {
            if (k == Kind.RANKING && !usesRanking())
                continue;
            Object component = create(k);
            data.put(k.key(), Json.object("name", Components.nameOf(component), "settings",
                    new LinkedHashMap<String, Object>(Components.settings(component))));
        }
        return data;
    }

    /**
     * Rebuilds an experiment from {@link #describe()} data. Settings that a
     * component no longer has are left out, so that results stored by an
     * earlier version of a component can still be read.
     */
    public static Experiment from(Map<String, Object> data) {
        Experiment e = new Experiment();
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            if (entry.getValue() instanceof Map<?, ?> component) {
                String name = String.valueOf(component.get("name"));
                e.set(entry.getKey(), name);
                List<String> known = new ArrayList<>();
                for (Kind kind : Kind.values())
                    if (kind.key().equals(entry.getKey()))
                        for (Components.Parameter p : Components.find(kind, name).parameters())
                            known.add(p.name());
                for (Map.Entry<String, Object> s : Json.map(component.get("settings")).entrySet())
                    if (known.contains(s.getKey()))
                        e.set(entry.getKey() + "." + s.getKey(), String.valueOf(s.getValue()));
            } else {
                Object v = entry.getValue();
                e.set(entry.getKey(), v instanceof Double d ? String.valueOf(d.longValue()) : String.valueOf(v));
            }
        }
        return e;
    }

    // ------------------------------------------------------------ components

    private Object create(Kind kind) {
        String component = components.get(kind);
        if (component == null && kind == Kind.RANKING)
            component = newProblem() instanceof GameProblem ? "SwissTournament" : "Absolute";
        if (component == null)
            throw new IllegalArgumentException("The experiment names no " + kind.key() + ".");
        Object instance = Components.create(kind, component);
        for (Map.Entry<String, String> s : settings.get(kind).entrySet())
            Components.set(instance, s.getKey(), s.getValue());
        return instance;
    }

    private boolean usesRanking() {
        return !(newProblem() instanceof GameProblem game && game.roles() != null);
    }

    public Problem newProblem() {
        return (Problem) create(Kind.PROBLEM);
    }

    public Representation newRepresentation() {
        return (Representation) create(Kind.REPRESENTATION);
    }

    public Method newMethod() {
        return (Method) create(Kind.METHOD);
    }

    public Ranking newRanking() {
        return (Ranking) create(Kind.RANKING);
    }

    /**
     * Says why this combination of problem, representation and method cannot
     * work, or returns null if it can. Checked before a run starts.
     */
    public String unsupported() {
        Problem problem = newProblem();
        String reason = newMethod().unsupported(problem, newRepresentation());
        if (reason == null && usesRanking())
            reason = newRanking().unsupported(problem);
        return reason == null ? null : "This combination does not work: " + reason + ".";
    }

    /** Name of the component of a kind that will be used, defaults included; null if it cannot be told yet. */
    public String componentName(Kind kind) {
        try {
            return kind == Kind.RANKING && !usesRanking() ? null : Components.nameOf(create(kind));
        } catch (IllegalArgumentException e) {
            return components.get(kind);
        }
    }

    /** Name of the chosen component of a kind, or null if none was chosen. */
    public String component(Kind kind) {
        return components.get(kind);
    }

    // ------------------------------------------------------------------- run

    /**
     * Carries out one run.
     *
     * @param run       index of the run, 0 .. runs-1; its seed is seed + run
     * @param listeners informed after every generation
     * @return the finished run with its history, champions and final populations
     */
    public Evolution run(int run, Evolution.Listener... listeners) {
        Evolution evolution = start(run, listeners);
        evolution.execute();
        return evolution;
    }

    /**
     * Prepares a run without starting it, for callers that need the
     * {@link Evolution} beforehand (to stop or pause it from another thread).
     * Call {@link #execute} on the result.
     */
    public Evolution start(int run, Evolution.Listener... listeners) {
        return start(run, 0, listeners);
    }

    /**
     * Like {@link #start(int, Evolution.Listener...)} with a given number of
     * evaluation threads, whatever the experiment says. Used when several runs
     * share the machine; the result does not depend on it.
     */
    public Evolution start(int run, int threads, Evolution.Listener... listeners) {
        Evolution evolution = new Evolution(this, run, threads);
        for (Evolution.Listener l : listeners)
            evolution.addListener(l);
        return evolution;
    }

    /** Carries out a run prepared with {@link #start}. Returns when the run is over. */
    public static void execute(Evolution evolution) {
        evolution.execute();
    }
}
