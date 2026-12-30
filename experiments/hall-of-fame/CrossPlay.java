import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import frevo.core.Controller;
import frevo.core.GameProblem;
import frevo.core.Results;
import frevo.core.Trial;

/**
 * Does a hall of fame make co-evolved animals better? Takes the final prey and predators of every run of every
 * variant (a sub-directory of the results directory), lets all of them meet in the same worlds, and compares the
 * variants by how their animals do against the final animals of <em>all</em> the other runs, which none of them
 * has met during evolution, and against the champions of their own past.
 *
 * <pre>
 * java -cp target/classes experiments/hall-of-fame/CrossPlay.java results/hall-of-fame/predator-prey [worlds]
 * </pre>
 *
 * Written as a script (run with the Java launcher directly, no compilation step).
 */
public class CrossPlay {

    static GameProblem problem;
    static int worlds = 6;

    record Animals(String variant, int run, Results.Run data, Results.Candidate prey, Results.Candidate predator) {
    }

    static double score(Controller prey, Controller predator, int role, long world) {
        GameProblem game = (GameProblem) problem.getClass().cast(newProblem());
        return game.play(new Controller[] { prey.copy(), predator.copy() }, new Trial(0xC0FFEEL + world))[role];
    }

    static Results.Run sample;

    static Object newProblem() {
        return sample.experiment().newProblem();
    }

    public static void main(String[] args) throws IOException {
        Path directory = Path.of(args[0]);
        if (args.length > 1)
            worlds = Integer.parseInt(args[1]);
        List<String> variants = new ArrayList<>();
        List<Animals> all = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(directory)) {
            for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                variants.add(dir.getFileName().toString());
                try (Stream<Path> files = Files.list(dir)) {
                    for (Path file : files.filter(f -> f.getFileName().toString().matches("run-\\d+\\.json")).sorted()
                            .toList()) {
                        Results.Run run = Results.load(file);
                        all.add(new Animals(dir.getFileName().toString(), run.run(), run, run.best("prey"),
                                run.best("predator")));
                    }
                }
            }
        }
        sample = all.get(0).data();
        problem = (GameProblem) sample.experiment().newProblem();
        String[] roles = problem.roles(); // prey first
        int preyRole = roles[0].equals("prey") ? 0 : 1, predatorRole = 1 - preyRole;

        int n = all.size();
        double[] preyAgainstAll = new double[n], predatorAgainstAll = new double[n];
        double[] preyHistory = new double[n], predatorHistory = new double[n];
        IntStream.range(0, n).parallel().forEach(i -> {
            Animals a = all.get(i);
            double prey = 0, predator = 0;
            int count = 0;
            for (int j = 0; j < n; j++) {
                if (j == i)
                    continue;
                for (int w = 0; w < worlds; w++) {
                    prey += score(a.prey().representation(), all.get(j).predator().representation(), preyRole, w);
                    predator += score(all.get(j).prey().representation(), a.predator().representation(), predatorRole, w);
                    count++;
                }
            }
            preyAgainstAll[i] = prey / count;
            predatorAgainstAll[i] = predator / count;
            // against the champions of its own past (every 10th generation)
            double pastPrey = 0, pastPredator = 0;
            int pp = 0, pq = 0;
            for (Results.Candidate old : a.data().champions()) {
                if (old.generation() % 10 != 0 || old.generation() == 0)
                    continue;
                for (int w = 0; w < 2; w++) {
                    if (old.population().equals("predator")) {
                        pastPrey += score(a.prey().representation(), old.representation(), preyRole, 100 + w);
                        pp++;
                    } else {
                        pastPredator += score(old.representation(), a.predator().representation(), predatorRole, 100 + w);
                        pq++;
                    }
                }
            }
            preyHistory[i] = pp == 0 ? Double.NaN : pastPrey / pp;
            predatorHistory[i] = pq == 0 ? Double.NaN : pastPredator / pq;
        });

        System.out.printf("%d runs in %d variants, %d worlds per pairing%n%n", n, variants.size(), worlds);
        System.out.println("| variant | runs | prey vs all other predators | predators vs all other prey | prey vs own past | predators vs own past |");
        System.out.println("|---|---|---|---|---|---|");
        for (String v : variants) {
            List<Integer> idx = IntStream.range(0, n).filter(i -> all.get(i).variant().equals(v)).boxed().toList();
            System.out.printf("| %s | %d | %s | %s | %s | %s |%n", v, idx.size(), format(preyAgainstAll, idx),
                    format(predatorAgainstAll, idx), format(preyHistory, idx), format(predatorHistory, idx));
        }
        System.out.println("\nDifference to the first variant (" + variants.get(0)
                + "), mean and 95 % interval from resampling the runs:\n");
        System.out.println("| variant | prey vs all | predators vs all | prey vs past | predators vs past |");
        System.out.println("|---|---|---|---|---|");
        List<Integer> base = IntStream.range(0, n).filter(i -> all.get(i).variant().equals(variants.get(0))).boxed()
                .toList();
        for (String v : variants.subList(1, variants.size())) {
            List<Integer> idx = IntStream.range(0, n).filter(i -> all.get(i).variant().equals(v)).boxed().toList();
            System.out.printf("| %s | %s | %s | %s | %s |%n", v, diff(preyAgainstAll, base, idx),
                    diff(predatorAgainstAll, base, idx), diff(preyHistory, base, idx), diff(predatorHistory, base, idx));
        }
    }

    static double mean(double[] values, List<Integer> idx) {
        double sum = 0;
        int k = 0;
        for (int i : idx)
            if (!Double.isNaN(values[i])) {
                sum += values[i];
                k++;
            }
        return k == 0 ? Double.NaN : sum / k;
    }

    static String format(double[] values, List<Integer> idx) {
        double m = mean(values, idx), squares = 0;
        int k = 0;
        for (int i : idx)
            if (!Double.isNaN(values[i])) {
                squares += (values[i] - m) * (values[i] - m);
                k++;
            }
        double standardError = k > 1 ? Math.sqrt(squares / (k - 1) / k) : Double.NaN;
        return String.format("%.1f ± %.1f", m, standardError);
    }

    static String diff(double[] values, List<Integer> base, List<Integer> other) {
        Random random = new Random(1);
        double[] d = new double[4000];
        for (int b = 0; b < d.length; b++) {
            List<Integer> x = new ArrayList<>(), y = new ArrayList<>();
            for (int i = 0; i < base.size(); i++)
                x.add(base.get(random.nextInt(base.size())));
            for (int i = 0; i < other.size(); i++)
                y.add(other.get(random.nextInt(other.size())));
            d[b] = mean(values, y) - mean(values, x);
        }
        java.util.Arrays.sort(d);
        return String.format("%+.1f [%+.1f, %+.1f]", mean(values, other) - mean(values, base), d[(int) (d.length * 0.025)],
                d[(int) (d.length * 0.975)]);
    }
}
