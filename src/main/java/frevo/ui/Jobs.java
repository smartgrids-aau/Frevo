package frevo.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import frevo.core.Evolution;
import frevo.core.Experiment;
import frevo.core.Json;
import frevo.core.Representation;
import frevo.core.Results;
import frevo.core.Sweep;

/**
 * The experiments started from the workbench. A job is one experiment text;
 * with alternatives it has several variants, each with one or more runs. Jobs
 * are carried out one after the other, because a single run already uses all
 * processors for its evaluations.
 */
final class Jobs {

    /** One run of one variant, with its statistics as far as it has come. */
    static final class RunState {
        final int index;
        volatile String state = "waiting"; // waiting, running, done, stopped, failed
        final List<double[]> rows = new ArrayList<>(); // generation, evaluations, seconds, best, mean per population
        volatile List<String> populations = List.of("");
        volatile int planned;
        volatile Path file;

        RunState(int index) {
            this.index = index;
        }
    }

    static final class Variant {
        final String label;
        final Experiment experiment;
        final List<RunState> runs = new ArrayList<>();

        Variant(String label, Experiment experiment) {
            this.label = label;
            this.experiment = experiment;
            for (int i = 0; i < experiment.runs; i++)
                runs.add(new RunState(i));
        }
    }

    static final class Job {
        final int id;
        final String name, text;
        final Path directory;
        final List<Variant> variants = new ArrayList<>();
        volatile String state = "queued"; // queued, running, paused, done, stopped, failed
        volatile String error = "";
        volatile Evolution current;
        /** The latest champions of the run in progress, by population; copies, safe to use from other threads. */
        final Map<String, Representation> champions = new java.util.concurrent.ConcurrentHashMap<>();
        volatile Experiment currentExperiment;
        volatile boolean stopRequested;

        Job(int id, String name, String text, Path directory) {
            this.id = id;
            this.name = name;
            this.text = text;
            this.directory = directory;
        }
    }

    private final Path results;
    private final List<Job> jobs = new ArrayList<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "frevo-jobs");
        t.setDaemon(true);
        return t;
    });

    Jobs(Path results) {
        this.results = results;
    }

    synchronized List<Job> all() {
        return new ArrayList<>(jobs);
    }

    synchronized Job get(int id) {
        for (Job j : jobs)
            if (j.id == id)
                return j;
        throw new IllegalArgumentException("No job " + id);
    }

    /**
     * Checks the experiment text and queues it. Throws IllegalArgumentException
     * with a message for the user if the text or the combination is not valid.
     */
    synchronized Job start(String text, String requestedName) throws IOException {
        String name = requestedName == null || requestedName.isBlank() ? "experiment" : requestedName.trim()
                .replaceAll("[^A-Za-z0-9+=._-]", "-");
        List<Sweep.Variant> variants = Sweep.parse(text, name, List.of());
        if (variants.get(0).experiment().component(frevo.core.Components.Kind.PROBLEM) == null)
            throw new IllegalArgumentException("Choose a problem first.");
        name = variants.get(0).experiment().name;
        List<Sweep.Variant> possible = new ArrayList<>();
        String firstReason = null;
        for (Sweep.Variant v : variants) {
            Experiment e = v.experiment();
            e.format(); // creates every component and so checks every setting
            String reason = e.newMethod().unsupported(e.newProblem(), e.newRepresentation());
            if (reason == null && e.componentName(frevo.core.Components.Kind.RANKING) != null)
                reason = e.newRanking().unsupported(e.newProblem());
            if (reason == null)
                possible.add(v);
            else if (firstReason == null)
                firstReason = (v.label().isEmpty() ? "" : v.label() + ": ") + reason;
        }
        if (possible.isEmpty())
            throw new IllegalArgumentException("This combination does not work: " + firstReason + ".");

        Path directory = results.resolve(name);
        for (int n = 2; Files.exists(directory); n++) // never overwrite earlier results
            directory = results.resolve(name + "-" + n);
        Job job = new Job(jobs.size() + 1, directory.getFileName().toString(), text, directory);
        for (Sweep.Variant v : possible) {
            v.experiment().name = job.name;
            job.variants.add(new Variant(v.label(), v.experiment()));
        }
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("experiment.txt"), text);
        jobs.add(job);
        worker.submit(() -> carryOut(job));
        return job;
    }

    private void carryOut(Job job) {
        job.state = "running";
        try {
            for (Variant variant : job.variants) {
                Path directory = job.variants.size() == 1 ? job.directory
                        : job.directory.resolve(variant.label.replaceAll("[^A-Za-z0-9+=._,-]", "_"));
                Files.createDirectories(directory);
                Files.writeString(directory.resolve("experiment.frevo"), variant.experiment.format());
                for (RunState run : variant.runs) {
                    if (job.stopRequested) {
                        run.state = "stopped";
                        continue;
                    }
                    run.state = "running";
                    job.champions.clear();
                    job.currentExperiment = variant.experiment;
                    Evolution evolution = variant.experiment.start(run.index, (evo, g) -> {
                        double[] row = new double[3 + 2 * g.populations().size()];
                        row[0] = g.number();
                        row[1] = g.evaluations();
                        row[2] = g.seconds();
                        int i = 3;
                        for (Evolution.Stats s : g.populations().values()) {
                            row[i++] = s.best();
                            row[i++] = s.mean();
                        }
                        synchronized (run.rows) {
                            run.rows.add(row);
                        }
                        run.populations = List.copyOf(g.populations().keySet());
                        evo.populations().forEach((name, members) -> {
                            if (members.get(0).isEvaluated())
                                job.champions.put(name, members.get(0).copy());
                        });
                    });
                    run.planned = evolution.plannedGenerations();
                    job.current = evolution;
                    Experiment.execute(evolution);
                    run.file = directory.resolve(String.format("run-%03d.json", run.index));
                    Results.save(evolution, run.file);
                    run.state = job.stopRequested ? "stopped" : "done";
                }
            }
            job.state = job.stopRequested ? "stopped" : "done";
        } catch (Exception e) {
            job.state = "failed";
            job.error = e.getMessage() == null ? e.toString() : e.getMessage();
        } finally {
            job.current = null;
        }
    }

    void stop(Job job) {
        job.stopRequested = true;
        Evolution e = job.current;
        if (e != null)
            e.stop();
    }

    void pause(Job job, boolean pause) {
        Evolution e = job.current;
        if (e == null)
            return;
        if (pause) {
            e.pause();
            job.state = "paused";
        } else {
            e.resume();
            job.state = "running";
        }
    }

    /** A job for the browser. With {@code detail} the statistics of all runs are included. */
    static Map<String, Object> describe(Job job, boolean detail) {
        int total = 0, finished = 0;
        double progress = 0;
        List<Object> variants = new ArrayList<>();
        for (Variant v : job.variants) {
            List<Object> runs = new ArrayList<>();
            for (RunState r : v.runs) {
                total++;
                int generations;
                double best = Double.NaN;
                List<Object> bests = new ArrayList<>(), means = new ArrayList<>();
                synchronized (r.rows) {
                    generations = r.rows.size();
                    for (double[] row : r.rows) {
                        if (detail) {
                            bests.add(round(row[3]));
                            means.add(round(row[4]));
                        }
                        best = row[3];
                    }
                }
                boolean over = !r.state.equals("running") && !r.state.equals("waiting");
                if (over)
                    finished++;
                progress += over ? 1 : r.planned == 0 ? 0 : Math.min(1, generations / (double) r.planned);
                Map<String, Object> run = Json.object("run", r.index, "state", r.state, "generations", generations,
                        "planned", r.planned, "best", best);
                if (detail) {
                    run.put("bestCurve", bests);
                    run.put("meanCurve", means);
                    run.put("populations", r.populations);
                }
                runs.add(run);
            }
            variants.add(Json.object("label", v.label, "runs", runs));
        }
        return Json.object("id", job.id, "name", job.name, "state", job.state, "error", job.error, "progress",
                total == 0 ? 0 : progress / total, "runsTotal", total, "runsFinished", finished, "variants", variants,
                "text", detail ? job.text : "");
    }

    private static double round(double v) {
        return Double.isFinite(v) ? Double.parseDouble(String.format(java.util.Locale.ROOT, "%.6g", v)) : v;
    }

    /** The champion of the run in progress, for a look at what evolution has come up with so far. */
    Map<String, Object> replayCurrent(Job job, long seed) {
        Experiment experiment = job.currentExperiment;
        if (experiment == null || job.champions.isEmpty())
            throw new IllegalArgumentException("Nothing to show yet.");
        Map<String, Representation> champions = new LinkedHashMap<>(job.champions);
        frevo.core.Problem problem = experiment.newProblem();
        List<frevo.core.Controller> players = new ArrayList<>();
        if (problem instanceof frevo.core.GameProblem game) {
            String[] roles = game.roles();
            for (int i = 0; i < game.players(); i++) {
                Representation r = champions.get(roles == null ? "" : roles[i]);
                if (r == null)
                    throw new IllegalArgumentException("Not every side has been evaluated yet.");
                players.add(r);
            }
        } else {
            players.add(champions.get(""));
        }
        return Results.describe(Results.replay(experiment, players, seed));
    }
}
