package frevo.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import frevo.core.Components;
import frevo.core.Components.Description;
import frevo.core.Components.Kind;
import frevo.core.Components.Parameter;
import frevo.core.Evolution;
import frevo.core.Experiment;
import frevo.core.Results;
import frevo.core.Sweep;
import frevo.report.Charts;
import frevo.report.Summary;

/** The command line of FREVO. Run without arguments for help. */
public final class Main {

    private static final String HELP = """
            FREVO - framework for evolutionary design

            usage: frevo <command> [arguments]

              ui                           open the workbench in the browser: set up, run,
                                           watch and compare experiments (--port <n>, --no-browser)
              list                         show all components
              list --markdown              the same as a Markdown document with all settings
              info <component>             describe a component and its settings
              run <file> [key=value ...]   run an experiment file; settings given on the
                                           command line override the file
              run problem=<name> [...]     run without a file, e.g.
                                             frevo run problem=Xor method.generations=50
              show <result.json>           summarise a stored run
              show <result.json> --csv     its statistics per generation as CSV
              replay <result.json> [n]     replay the best (or n-th best) candidate of a run
                                           and write the pictures as replay.html
                 --generation <g>          replay the best candidate as of generation g instead
                 --population <name>       which population (games with roles, e.g. prey)
                 --seed <n>                other random conditions
                 --out <file.html>         where to write the page
              export <result.json> <lang>  write the best candidate of a run as source code for a
                                           robot, a microcontroller or a game: c, arduino,
                                           python, java, csharp or javascript; c-fixed and
                                           arduino-fixed use integer arithmetic only
                                           (same options as replay to pick another candidate)
              new <kind> <Name>            create the source file of a new problem,
                                           representation, method or ranking to fill in

              report <results dir>         compare the runs (and variants) in a directory:
                                           table, convergence chart, spread of the results
                 --retest <n>              also test every run's best candidate on n new
                                           sets of conditions (fair on noisy problems)

            options for run:
              --out <dir>                  where results go (default: results/<name>)
              --quiet                      print only the summary
              --resume                     skip runs that are already stored
              --jobs <n>                   runs at the same time (default: as many as the
                                           processors allow; each run gets its share of them)

            An experiment that lists alternatives, e.g. representation = FeedForwardNet | RecurrentNet,
            runs every combination and prints a comparison.
            """;

    /** Options that are followed by a value. */
    private static final List<String> WITH_VALUE = List.of("--out", "--jobs", "--port", "--retest", "--seed", "--generation",
            "--population");

    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT);
        System.setOut(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true,
                java.nio.charset.StandardCharsets.UTF_8));
        try {
            if (args.length == 0 || args[0].equals("help") || args[0].equals("--help") || args[0].equals("-h")) {
                System.out.print(HELP);
                return;
            }
            List<String> rest = new ArrayList<>(List.of(args).subList(1, args.length));
            String last = args[args.length - 1];
            if (WITH_VALUE.contains(last))
                throw new IllegalArgumentException(last + " needs a value. Try: frevo help");
            switch (args[0]) {
                case "list" -> {
                    if (rest.contains("--markdown"))
                        System.out.print(Catalogue.markdown());
                    else
                        list();
                }
                case "new" -> Catalogue.scaffold(rest);
                case "info" -> info(rest);
                case "run" -> run(rest);
                case "show" -> show(rest);
                case "report" -> report(rest);
                case "ui" -> ui(rest);
                case "replay" -> Replays.command(rest);
                case "export" -> Exports.command(rest);
                default -> throw new IllegalArgumentException("Unknown command '" + args[0] + "'. Try: frevo help");
            }
        } catch (NumberFormatException e) {
            System.err.println("frevo: a number was expected: " + e.getMessage());
            System.exit(1);
        } catch (java.nio.file.NoSuchFileException e) {
            System.err.println("frevo: there is no file " + e.getMessage());
            System.exit(1);
        } catch (IllegalArgumentException | IOException e) {
            System.err.println("frevo: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void list() {
        for (Kind kind : Kind.values()) {
            System.out.println(kind.key() + "s");
            for (Description d : Components.all(kind))
                System.out.printf("  %-20s %s%n", d.name(), firstSentence(d.doc()));
            System.out.println();
        }
        System.out.println("More about one of them: frevo info <name>");
    }

    private static String firstSentence(String text) {
        int end = text.indexOf(". ");
        return end < 0 ? text : text.substring(0, end + 1);
    }

    private static void info(List<String> args) {
        if (args.isEmpty())
            throw new IllegalArgumentException("usage: frevo info <component>");
        boolean found = false;
        for (Description d : Components.all()) {
            if (!d.name().equalsIgnoreCase(args.get(0)))
                continue;
            found = true;
            System.out.println(d.name() + " (" + d.kind().key() + ")");
            System.out.println("  " + d.doc());
            if (!d.parameters().isEmpty())
                System.out.println();
            for (boolean fine : new boolean[] { false, true }) {
                List<Parameter> shown = d.parameters().stream().filter(p -> p.fine() == fine).toList();
                if (fine && !shown.isEmpty())
                    System.out.println("\n  Fine tuning (the defaults were measured; rarely worth changing):\n");
                for (Parameter p : shown) {
                    String range = p.choices().isEmpty() ? "" : " " + p.choices();
                    System.out.printf("  %s.%s = %s   (%s%s)%n      %s%n", d.kind().key(), p.name(), p.shownDefault(),
                            p.type(), range, p.doc());
                }
            }
        }
        if (!found)
            throw new IllegalArgumentException("No component named '" + args.get(0) + "'. Try: frevo list");
    }

    private static void run(List<String> args) throws IOException {
        Path file = null, out = null;
        boolean quiet = false, resume = false;
        int jobs = 0;
        List<String> overrides = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            String a = args.get(i);
            if (a.equals("--out"))
                out = Path.of(args.get(++i));
            else if (a.equals("--quiet"))
                quiet = true;
            else if (a.equals("--resume"))
                resume = true;
            else if (a.equals("--jobs"))
                jobs = Integer.parseInt(args.get(++i));
            else if (a.contains("="))
                overrides.add(a);
            else
                file = Path.of(a);
        }
        String text = file == null ? "" : Files.readString(file);
        String fileName = file == null ? null : file.getFileName().toString().replaceFirst("\\.[^.]*$", "");
        List<Sweep.Variant> variants;
        try {
            variants = Sweep.parse(text, fileName == null ? "experiment" : fileName, overrides);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException((file == null ? "" : file + ", ") + e.getMessage());
        }

        // Plan: every run of every variant is a task; the tasks share the machine.
        List<Batch> batches = new ArrayList<>();
        Path base = null;
        for (Sweep.Variant variant : variants) {
            Experiment experiment = variant.experiment();
            if (experiment.component(Kind.PROBLEM) == null)
                throw new IllegalArgumentException("Nothing to run. Give an experiment file or problem=<name>.");
            if (experiment.name.equals("experiment") && fileName == null)
                experiment.name = experiment.component(Kind.PROBLEM);
            base = out != null ? out : Path.of("results", experiment.name);
            Path directory = variants.size() == 1 ? base
                    : base.resolve(variant.label().replaceAll("[^A-Za-z0-9+=._,-]", "_"));
            String unsupported = experiment.unsupported();
            if (unsupported != null && variants.size() == 1)
                throw new IllegalArgumentException(unsupported);
            batches.add(new Batch(variant.label(), experiment, directory, unsupported));
        }
        runBatches(batches, jobs, quiet, resume);
        if (variants.size() > 1) {
            System.out.println();
            System.out.print(Summary.table(Summary.load(base)));
            System.out.println("\nCharts and this table as a document:  frevo report " + base);
        }
    }

    /** The runs of one variant. */
    private static final class Batch {
        final String label;
        final Experiment experiment;
        final Path directory;
        final String unsupported;
        final double[] finals;

        Batch(String label, Experiment experiment, Path directory, String unsupported) {
            this.label = label;
            this.experiment = experiment;
            this.directory = directory;
            this.unsupported = unsupported;
            this.finals = new double[experiment.runs];
        }

        Path file(int run) {
            return directory.resolve(String.format("run-%03d.json", run));
        }
    }

    private record Task(Batch batch, int run) {
    }

    /**
     * Carries out all runs that are not stored yet. With several runs to do
     * they run side by side and each gets a share of the processors; the
     * results do not depend on how the machine is shared.
     *
     * @param jobs runs at the same time; 0 chooses as many as the processors allow
     */
    private static void runBatches(List<Batch> batches, int jobs, boolean quiet, boolean resume) throws IOException {
        List<Task> todo = new ArrayList<>();
        for (Batch b : batches) {
            if (b.unsupported != null)
                continue;
            Files.createDirectories(b.directory);
            Files.writeString(b.directory.resolve("experiment.frevo"), b.experiment.format());
            for (int run = 0; run < b.experiment.runs; run++) {
                if (resume && Files.exists(b.file(run))) { // finished earlier; interrupted batches continue where they stopped
                    double[] best = Results.load(b.file(run)).column("best");
                    b.finals[run] = best[best.length - 1];
                } else {
                    todo.add(new Task(b, run));
                }
            }
        }
        int cores = Runtime.getRuntime().availableProcessors();
        int explicit = todo.isEmpty() ? 0 : todo.get(0).batch.experiment.threads;
        int perRun;
        if (explicit > 0) {
            perRun = explicit;
            if (jobs <= 0)
                jobs = Math.max(1, Math.min(todo.size(), cores / perRun));
        } else if (jobs > 0) {
            perRun = Math.max(1, cores / jobs);
        } else {
            jobs = Math.max(1, Math.min(todo.size(), cores));
            perRun = Math.max(1, cores / jobs);
        }
        final int threads = perRun;
        final boolean verbose = !quiet && jobs == 1;
        final boolean labelled = batches.size() > 1;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(jobs);
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        Object lock = new Object();
        for (Task task : todo) {
            futures.add(pool.submit(() -> {
                Batch b = task.batch();
                try {
                    Evolution evolution = b.experiment.start(task.run(), threads, (evo, g) -> {
                        if (verbose)
                            System.out.printf("run %d  generation %4d  best %s%n", task.run(), g.number(), bests(g));
                    });
                    Experiment.execute(evolution);
                    Results.save(evolution, b.file(task.run()));
                    Evolution.Generation last = evolution.history().get(evolution.history().size() - 1);
                    b.finals[task.run()] = last.best();
                    synchronized (lock) {
                        System.out.printf("run %d (seed %d): %d generations, %d evaluations, %.1f s, best %s -> %s%s%n",
                                task.run(), evolution.seed(), last.number() + 1, last.evaluations(), last.seconds(),
                                bests(last), b.file(task.run()), labelled ? "  [" + b.label + "]" : "");
                    }
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }));
        }
        pool.shutdown();
        try {
            for (java.util.concurrent.Future<?> f : futures)
                f.get();
        } catch (InterruptedException e) {
            pool.shutdownNow();
            throw new IllegalStateException("interrupted", e);
        } catch (java.util.concurrent.ExecutionException e) {
            pool.shutdownNow();
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException r)
                throw r;
            throw new IllegalStateException(cause);
        }
        for (Batch b : batches) {
            if (labelled)
                System.out.println("== " + b.label);
            if (b.unsupported != null) {
                System.out.println("skipped. " + b.unsupported); // a sweep may contain pairs that cannot work
                continue;
            }
            if (b.experiment.runs > 1) {
                double mean = 0, squares = 0;
                for (double f : b.finals)
                    mean += f / b.finals.length;
                for (double f : b.finals)
                    squares += (f - mean) * (f - mean) / b.finals.length;
                double deviation = Math.sqrt(squares) < 1e-12 * Math.max(1, Math.abs(mean)) ? 0 : Math.sqrt(squares);
                System.out.printf("%d runs: best fitness %.4g +- %.2g (mean, standard deviation)%n", b.finals.length,
                        mean, deviation);
            }
        }
    }

    private static void ui(List<String> args) throws IOException {
        int port = 8080;
        boolean browser = true;
        for (int i = 0; i < args.size(); i++) {
            if (args.get(i).equals("--port"))
                port = Integer.parseInt(args.get(++i));
            else if (args.get(i).equals("--no-browser"))
                browser = false;
            else
                throw new IllegalArgumentException("usage: frevo ui [--port <n>] [--no-browser]");
        }
        frevo.ui.Server server;
        try {
            server = new frevo.ui.Server(port, Path.of(""));
        } catch (java.net.BindException e) {
            throw new IllegalArgumentException("Port " + port + " is in use. Try: frevo ui --port " + (port + 1));
        }
        server.start();
        System.out.println("FREVO workbench: " + server.url() + "   (stop with Ctrl+C)");
        if (browser && java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(
                java.awt.Desktop.Action.BROWSE)) {
            try {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(server.url()));
            } catch (Exception e) {
                // no browser to open; the address is printed above
            }
        }
        try {
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            server.stop();
        }
    }

    private static void report(List<String> args) throws IOException {
        if (args.isEmpty())
            throw new IllegalArgumentException("usage: frevo report <results directory> [--retest <trials>]");
        Path directory = Path.of(args.get(0));
        List<Summary.Group> groups = Summary.load(directory);
        int retest = args.indexOf("--retest") >= 0 ? Integer.parseInt(args.get(args.indexOf("--retest") + 1)) : 0;
        if (retest > 0)
            Summary.retest(groups, retest);
        String name = directory.getFileName().toString();
        Results.Run first = groups.get(0).runs.get(0);
        StringBuilder text = new StringBuilder("# " + name + "\n\n");
        text.append(groups.size() == 1 ? "One experiment, " : groups.size() + " variants, ")
                .append(groups.get(0).runs.size()).append(" runs each. Problem: ")
                .append(first.experiment().component(Kind.PROBLEM)).append(".\n\n");
        text.append(Summary.table(groups)).append('\n');
        text.append("*Final best* is the best fitness in the last generation of a run. ")
                .append("*Evaluations* counts simulations, the fair measure of effort when methods differ in population size.\n");
        if (retest > 0) {
            text.append("*Retest* is the final best candidate of each run tested again on ").append(retest)
                    .append(" new sets of conditions: on noisy problems that, not the final best, is the quality to compare.\n");
            String curves = Summary.retestCurves(groups);
            if (!curves.isEmpty())
                text.append("\nRetest of the best candidate along the way (mean over the runs):\n\n").append(curves);
        }
        text.append("\n![Best fitness over the generations](convergence.svg)\n\n");
        text.append("![Final best fitness of every run](finals.svg)\n");
        if (groups.size() > Charts.MAX_SERIES)
            text.append("\nThe charts show the first " + Charts.MAX_SERIES + " variants; the table has all of them.\n");
        text.append("\n## Settings\n\nOf the first variant; the others differ in what their names say.\n\n```\n")
                .append(first.experiment().format()).append("```\n");
        Files.writeString(directory.resolve("convergence.svg"), Charts.convergence(groups,
                "Best fitness over the generations (mean of " + groups.get(0).runs.size() + " runs, band: one standard deviation)"));
        Files.writeString(directory.resolve("finals.svg"), Charts.finals(groups, "Final best fitness of every run"));
        Files.writeString(directory.resolve("report.md"), text.toString());
        System.out.print(Summary.table(groups));
        System.out.println("\n-> " + directory.resolve("report.md") + " with convergence.svg and finals.svg");
    }

    private static String bests(Evolution.Generation g) {
        StringBuilder text = new StringBuilder();
        g.populations().forEach((name, stats) -> text.append(text.length() > 0 ? "  " : "")
                .append(name.isEmpty() ? "" : name + " ").append(String.format("%.5g", stats.best())));
        return text.toString();
    }

    private static void show(List<String> args) throws IOException {
        if (args.isEmpty())
            throw new IllegalArgumentException("usage: frevo show <result.json>");
        Results.Run run = Results.load(Path.of(args.get(0)));
        if (args.contains("--csv")) {
            System.out.println(String.join(",", run.columns()));
            for (double[] row : run.rows()) {
                StringBuilder line = new StringBuilder();
                for (double v : row)
                    line.append(line.length() > 0 ? "," : "").append(v == Math.rint(v) ? String.valueOf((long) v)
                            : String.valueOf(v));
                System.out.println(line);
            }
            return;
        }
        System.out.print(run.experiment().format());
        System.out.println();
        System.out.println("run " + run.run() + ", seed " + run.seed() + ", " + run.rows().size() + " generations");
        run.populations().forEach((name, members) -> System.out.printf("population %s: %d candidates, best fitness %.5g (%s)%n",
                name.isEmpty() ? "(single)" : name, members.size(), members.get(0).fitness(),
                members.get(0).representation().summary()));
        System.out.println(run.champions().size() + " champions stored along the way");
    }
}
