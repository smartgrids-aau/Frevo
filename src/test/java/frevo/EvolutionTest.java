package frevo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import frevo.cli.Main;
import frevo.core.Evolution;
import frevo.core.Experiment;
import frevo.core.Results;

/** Whole runs: methods find solutions, runs can be repeated, results can be stored and replayed. */
class EvolutionTest {

    private static Experiment experiment(String... keysAndValues) {
        Experiment e = new Experiment();
        for (int i = 0; i < keysAndValues.length; i += 2)
            e.set(keysAndValues[i], keysAndValues[i + 1]);
        return e;
    }

    private static double[] bests(Evolution evolution) {
        return evolution.history().stream().mapToDouble(Evolution.Generation::best).toArray();
    }

    @Test
    void gaSolvesXor() {
        Evolution run = experiment("problem", "Xor", "method.generations", "150").run(0);
        assertTrue(run.best().fitness() > -0.01, "best fitness " + run.best().fitness());
        assertTrue(run.history().size() < 150, "the run stops when the problem is solved");
    }

    @Test
    void theBudgetEndsARunAtTheSameNumberOfEvaluationsForEveryMethod() {
        for (String method : new String[] { "GA", "CellularEA", "RandomSearch" }) {
            Evolution run = experiment("problem", "Light", "method", method, "method.generations", "100000",
                    "budget", "700").run(0);
            long evaluations = run.history().get(run.history().size() - 1).evaluations();
            assertTrue(evaluations >= 700 && evaluations < 700 + 200, method + ": " + evaluations + " evaluations");
        }
    }

    @Test
    void theSizeOfAMutationIsTheRepresentationsAndTheMethodScalesIt() {
        Experiment e = experiment("problem", "Xor", "representation", "FeedForwardNet", "representation.mutationStrength",
                "0.2");
        frevo.core.Representation r = e.newRepresentation();
        r.init(2, 1, new java.util.Random(1));
        frevo.core.Representation small = r.copy(), same = r.copy(), large = r.copy(), none = r.copy();
        small.mutate(new java.util.Random(5), 0.5);
        same.mutate(new java.util.Random(5), 1);
        large.mutate(new java.util.Random(5), 3);
        none.mutate(new java.util.Random(5), 0);
        assertEquals(0, r.distance(none), 1e-12, "a multiplier of 0 changes nothing");
        assertTrue(r.distance(small) < r.distance(same) && r.distance(same) < r.distance(large),
                "a larger multiplier gives a larger step: " + r.distance(small) + " " + r.distance(same) + " "
                        + r.distance(large));
        // the multiplier is the method's setting, the strength the representation's
        assertEquals(5.0 / 3, Double.parseDouble(experiment("problem", "Xor", "method", "GA").format().lines()
                .filter(l -> l.startsWith("method.mutationScale")).findFirst().get().split("= ")[1]), 1e-12);
        assertEquals("0.2", e.format().lines().filter(l -> l.startsWith("representation.mutationStrength")).findFirst()
                .get().split("= ")[1]);
    }

    @Test
    void theMutationRateAdaptsWithinItsBoundsAndRunsStayReproducible() throws Exception {
        for (String method : new String[] { "GA", "CellularEA" }) {
            Evolution one = experiment("problem", "CartPole", "problem.task", "SWING_UP", "method", method,
                    "method.generations", "40", "threads", "1").run(0);
            Evolution many = experiment("problem", "CartPole", "problem.task", "SWING_UP", "method", method,
                    "method.generations", "40", "threads", "4").run(0);
            assertArrayEquals(bests(one), bests(many), method + ": the same run on any number of threads");
            Results.Run stored = Results.read(frevo.core.Json.read(frevo.core.Json.write(Results.describe(one))));
            double[] rate = stored.column("rate");
            assertTrue(rate.length > 5, "the rate is part of the statistics");
            boolean moved = false;
            for (int g = 0; g < rate.length; g++) {
                assertTrue(Double.isNaN(rate[g]) || rate[g] >= 0.01 && rate[g] <= 1, method + ": rate " + rate[g]);
                moved |= g > 1 && rate[g] != rate[g - 1];
            }
            assertTrue(moved, method + ": the rate does not adapt");
            Evolution off = experiment("problem", "CartPole", "problem.task", "SWING_UP", "method", method,
                    "method.generations", "5", "method.rateAdaptation", "OFF").run(0);
            assertFalse(Results.read(frevo.core.Json.read(frevo.core.Json.write(Results.describe(off)))).columns()
                    .contains("rate"), "no column without adaptation");
        }
    }

    /** The point of the drone problem: an evolved team covers clearly more than drones that fly at random. */
    @Test
    void anEvolvedTeamOfDronesBeatsRandomFlight() {
        String[] area = { "problem", "Drones", "problem.size", "20", "problem.drones", "3", "problem.steps", "150",
                "representation", "RecurrentNet", "representation.hidden", "4" };
        Evolution evolved = experiment(with(area, "method.generations", "40", "problem.flights", "3")).run(0);
        double[] coverage = new double[2];
        String[] pilots = { "EVOLVED", "RANDOM_DIRECTION" };
        for (int p = 0; p < 2; p++)
            for (int t = 0; t < 10; t++)
                coverage[p] += ((frevo.core.SingleProblem) experiment(with(area, "problem.pilot", pilots[p])).newProblem())
                        .evaluate(evolved.best().copy(), new frevo.core.Trial(5000 + t)) / 10;
        assertTrue(coverage[0] > coverage[1] * 1.15, "evolved " + coverage[0] + " against random " + coverage[1]);
    }

    @Test
    void dronesThatCoverEverythingAreRewardedForTheTimeLeft() {
        frevo.core.SingleProblem small = (frevo.core.SingleProblem) experiment("problem", "Drones", "problem.size", "5",
                "problem.steps", "2000", "problem.obstacles", "0.2", "problem.pilot", "RANDOM_WALK").newProblem();
        double score = small.evaluate(experiment("problem", "Xor").run(0).best(), new frevo.core.Trial(1)); // the controller is not asked
        assertTrue(score > 1.5 && score < 2, "all cells of a small area are visited early: " + score);
    }

    private static String[] with(String[] settings, String... more) {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(settings), java.util.stream.Stream.of(more))
                .toArray(String[]::new);
    }

    @Test
    void cellularEaBalancesThePole() {
        Evolution run = experiment("problem", "CartPole", "representation", "RecurrentNet", "method", "CellularEA",
                "method.generations", "60").run(0);
        assertEquals(1.0, run.best().fitness(), 1e-9);
    }

    @Test
    void evolutionBeatsRandomSearch() {
        double ga = 0, random = 0;
        for (int run = 0; run < 3; run++) {
            ga += experiment("problem", "Light", "problem.episodes", "6", "method.generations", "25").run(run).best()
                    .fitness();
            random += experiment("problem", "Light", "problem.episodes", "6", "method", "RandomSearch",
                    "method.generations", "25").run(run).best().fitness();
        }
        assertTrue(ga > random, "GA " + ga + " should beat random search " + random);
    }

    @Test
    void memoryTaskNeedsMemory() {
        double without = experiment("problem", "TMaze", "method.generations", "40").run(0).best().fitness();
        double with = experiment("problem", "TMaze", "representation", "RecurrentNet", "method.generations", "80")
                .run(0).best().fitness();
        assertTrue(without <= 0.75, "a feed-forward net cannot do better than guessing: " + without);
        assertTrue(with > 0.9, "a recurrent net solves it: " + with);
    }

    @Test
    void sameSeedSameRunWhateverTheThreads() {
        Experiment one = experiment("problem", "Light", "problem.episodes", "4", "method.generations", "8", "threads",
                "1");
        Experiment four = experiment("problem", "Light", "problem.episodes", "4", "method.generations", "8", "threads",
                "4");
        assertArrayEquals(bests(one.run(0)), bests(four.run(0)));
        assertFalse(java.util.Arrays.equals(bests(one.run(0)), bests(one.run(1))), "another seed, another run");
    }

    @Test
    void tournamentsRankGames() {
        for (String ranking : List.of("SwissTournament", "FullTournament")) {
            Evolution run = experiment("problem", "Pong", "problem.steps", "200", "ranking", ranking,
                    "method.population", "8", "method.generations", "3").run(0);
            assertEquals(3, run.history().size());
            assertTrue(run.best().isEvaluated());
        }
    }

    @Test
    void coevolutionKeepsOnePopulationPerRole() {
        Evolution run = experiment("problem", "PredatorPrey", "problem.radius", "5", "problem.prey", "10",
                "problem.predators", "3", "problem.steps", "60", "problem.worlds", "1", "method", "Coevolution",
                "method.population", "6", "method.opponents", "2", "method.turn", "2", "method.generations", "6")
                .run(0);
        assertEquals(List.of("prey", "predator"), new ArrayList<>(run.populations().keySet()));
        assertEquals(6, run.history().size());
        assertTrue(run.champions().stream().anyMatch(c -> c.population().equals("predator")));
    }

    @Test
    void listenersSeeEveryGenerationAndCanStopTheRun() {
        List<Integer> seen = new ArrayList<>();
        Experiment e = experiment("problem", "CartPole", "problem.poles", "2", "method.generations", "50");
        Evolution run = e.run(0, (evolution, generation) -> {
            seen.add(generation.number());
            if (generation.number() == 4)
                evolution.stop();
        });
        assertEquals(List.of(0, 1, 2, 3, 4), seen);
        assertEquals(5, run.history().size());
    }

    @Test
    void resultsCanBeStoredLoadedAndReplayed(@TempDir Path directory) throws Exception {
        Evolution evolution = experiment("name", "stored", "problem", "CartPole", "representation", "SpikingNet",
                "method.generations", "5").run(0);
        Path file = directory.resolve("run.json");
        Results.save(evolution, file);
        Results.Run run = Results.load(file);

        assertEquals("stored", run.experiment().name);
        assertEquals(evolution.experiment().format(), run.experiment().format());
        assertArrayEquals(bests(evolution), run.column("best"));
        Results.Candidate best = run.best("");
        assertEquals(evolution.best().fitness(), best.fitness());
        assertEquals(0, evolution.best().distance(best.representation()));
        assertFalse(run.champions().isEmpty());

        Results.Replay replay = Results.replay(run, best, 1);
        assertFalse(replay.trial().frames().isEmpty());
    }

    @Test
    void replayOfAGameFindsTheOpponents(@TempDir Path directory) throws Exception {
        Evolution evolution = experiment("problem", "Soccer", "problem.steps", "50", "method.population", "6",
                "method.generations", "2").run(0);
        Path file = directory.resolve("run.json");
        Results.save(evolution, file);
        Results.Run run = Results.load(file);
        assertEquals(2, Results.replay(run, run.best(""), 1).scores().length);
    }

    @Test
    void commandLineRunsAnExperimentFile(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("quick.frevo");
        Files.writeString(file, "problem = Xor\nmethod.generations = 5\nruns = 2\n");
        Path out = directory.resolve("out");
        Main.main(new String[] { "run", file.toString(), "method.generations=3", "--quiet", "--out", out.toString() });
        assertTrue(Files.exists(out.resolve("run-000.json")));
        assertTrue(Files.exists(out.resolve("run-001.json")));
        assertTrue(Files.readString(out.resolve("experiment.frevo")).contains("method.generations = 3"),
                "command line settings override the file");
        Path page = directory.resolve("replay.html");
        Main.main(new String[] { "replay", out.resolve("run-000.json").toString(), "--out", page.toString() });
        assertTrue(Files.readString(page).contains("FrevoPlayer.mount"));
    }

    @Test
    void neatSolvesXorByGrowingStructure() {
        Evolution run = experiment("problem", "Xor", "representation", "NeatNet", "method", "NEAT",
                "method.generations", "200").run(0);
        assertTrue(run.best().fitness() > -0.01, "best fitness " + run.best().fitness());
        assertTrue(run.best().summary().matches("NeatNet, [1-9]\\d* hidden neurons.*"),
                "XOR needs at least one hidden neuron: " + run.best().summary());
    }

    @Test
    void neatBalancesTwoPoles() {
        Evolution run = experiment("problem", "CartPole", "problem.poles", "2", "representation", "NeatNet", "method",
                "NEAT", "method.generations", "150").run(0);
        assertEquals(1.0, run.best().fitness(), 1e-9);
    }

    @Test
    void cmaEsBalancesTwoPolesWithAFixedNetwork() {
        Evolution run = experiment("problem", "CartPole", "problem.poles", "2", "representation", "RecurrentNet",
                "representation.hidden", "3", "method", "CMAES", "method.population", "40", "method.generations", "150")
                .run(0);
        assertEquals(1.0, run.best().fitness(), 1e-9);
    }

    @Test
    void cmaEsNeedsAVectorGenome() {
        Experiment e = experiment("problem", "Xor", "representation", "MealyMachine", "method", "CMAES");
        assertTrue(org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> e.run(0))
                .getMessage().contains("vector"));
    }

    @Test
    void sweepsExpandToEveryCombination() {
        List<frevo.core.Sweep.Variant> variants = frevo.core.Sweep.parse("""
                problem = CartPole
                representation = FeedForwardNet | RecurrentNet
                method = GA | CellularEA | CMAES
                RecurrentNet.hidden = 3
                CMAES.population = 12
                """, "sweep", List.of("method.generations=7"));
        assertEquals(6, variants.size());
        assertEquals("FeedForwardNet+GA", variants.get(0).label());
        assertEquals("RecurrentNet+CMAES", variants.get(5).label());
        assertEquals(7, variants.get(5).experiment().newMethod().generations);
        assertEquals(12, ((frevo.methods.CMAES) variants.get(5).experiment().newMethod()).population);
        assertEquals(3, ((frevo.representations.RecurrentNet) variants.get(3).experiment().newRepresentation()).hidden);
        assertEquals("5", ((frevo.representations.FeedForwardNet) variants.get(0).experiment().newRepresentation()).hidden);
        assertEquals(1, frevo.core.Sweep.parse("problem = Xor", "one", List.of()).size());
    }

    @Test
    void reportComparesTheVariantsOfASweep(@TempDir Path directory) throws Exception {
        Path out = directory.resolve("cmp");
        Main.main(new String[] { "run", "problem=Xor", "method=GA | RandomSearch", "method.generations=15", "runs=3",
                "--quiet", "--out", out.toString() });
        Main.main(new String[] { "report", out.toString() });
        String report = Files.readString(out.resolve("report.md"));
        assertTrue(report.contains("| GA | 3 |") && report.contains("| RandomSearch | 3 |"), report);
        assertTrue(Files.readString(out.resolve("convergence.svg")).contains("<path"));
        assertTrue(Files.readString(out.resolve("finals.svg")).contains("<circle"));
        List<frevo.report.Summary.Group> groups = frevo.report.Summary.load(out);
        assertTrue(groups.get(0).mean > groups.get(1).mean, "the GA beats random search on XOR");
    }

    @Test
    void interruptedBatchesResume(@TempDir Path directory) throws Exception {
        Path out = directory.resolve("r");
        String[] command = { "run", "problem=Xor", "method.generations=3", "runs=2", "--quiet", "--resume", "--out",
                out.toString() };
        Main.main(command);
        long written = Files.getLastModifiedTime(out.resolve("run-000.json")).toMillis();
        Thread.sleep(20);
        Main.main(command);
        assertEquals(written, Files.getLastModifiedTime(out.resolve("run-000.json")).toMillis(),
                "a stored run is not repeated");
    }
}
