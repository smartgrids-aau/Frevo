package frevo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import frevo.core.Components;
import frevo.core.Components.Kind;
import frevo.core.Controller;
import frevo.core.GameProblem;
import frevo.core.Json;
import frevo.core.Problem;
import frevo.core.Representation;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

/** Contracts that every representation and every problem in the catalogue has to honour. */
class ComponentsTest {

    static Stream<String> representations() {
        return Components.all(Kind.REPRESENTATION).stream().map(d -> d.name());
    }

    static Stream<String> problems() {
        return Components.all(Kind.PROBLEM).stream().map(d -> d.name());
    }

    private static Representation create(String name, long seed) {
        Representation r = (Representation) Components.create(Kind.REPRESENTATION, name);
        r.init(4, 3, new Random(seed));
        return r;
    }

    /** Outputs for a fixed sequence of inputs, starting from a reset controller. */
    private static double[][] behaviour(Controller c) {
        c.reset();
        Random random = new Random(5);
        double[][] out = new double[12][];
        for (int i = 0; i < out.length; i++)
            out[i] = c.step(new double[] { random.nextDouble(), random.nextDouble(), -random.nextDouble(), i % 2 });
        return out;
    }

    @ParameterizedTest
    @MethodSource("representations")
    void outputsAreWithinZeroAndOne(String name) {
        for (double[] step : behaviour(create(name, 1))) {
            assertEquals(3, step.length);
            for (double v : step)
                assertTrue(v >= 0 && v <= 1, name + " returned " + v);
        }
    }

    @ParameterizedTest
    @MethodSource("representations")
    void resetRestoresTheInitialBehaviour(String name) {
        Representation r = create(name, 2);
        assertArrayEquals(behaviour(r), behaviour(r));
    }

    @ParameterizedTest
    @MethodSource("representations")
    void copyBehavesTheSameAndIsIndependent(String name) {
        Representation original = create(name, 3);
        original.setFitness(1.5);
        Representation copy = original.copy();
        assertEquals(1.5, copy.fitness());
        assertEquals(0, original.distance(copy));
        double[][] before = behaviour(original);
        assertArrayEquals(before, behaviour(copy));
        for (int i = 0; i < 20; i++)
            copy.mutate(new Random(i));
        assertTrue(original.distance(copy) > 0, "mutation changes the genome");
        assertFalse(copy.isEvaluated(), "a mutated candidate has no fitness");
        assertArrayEquals(before, behaviour(original), "the original is untouched");
    }

    @ParameterizedTest
    @MethodSource("representations")
    void genomeSurvivesJson(String name) {
        Representation original = create(name, 4);
        Representation restored = (Representation) Components.create(Kind.REPRESENTATION, name);
        restored.restore(4, 3, Json.read(Json.write(original.save())));
        assertEquals(0, original.distance(restored));
        assertArrayEquals(behaviour(original), behaviour(restored));
    }

    @ParameterizedTest
    @MethodSource("representations")
    void crossoverMixesTwoParents(String name) {
        Representation mother = create(name, 5), father = create(name, 6);
        boolean mixed = false;
        for (int i = 0; i < 10 && !mixed; i++) {
            Representation child = mother.copy();
            child.crossover(father, new Random(i));
            mixed = child.distance(mother) > 0 && child.distance(father) > 0;
            assertEquals(0, father.distance(create(name, 6)), "the other parent is not modified");
        }
        assertTrue(mixed, "a child should differ from both parents");
    }

    // ---------------------------------------------------------------- problems

    private static List<Controller> randomControllers(Problem problem, long seed) {
        int count = problem instanceof GameProblem game ? game.players() : 1;
        List<Controller> controllers = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Representation r = (Representation) Components.create(Kind.REPRESENTATION, "RecurrentNet");
            r.init(problem.inputs(), problem.outputs(), new Random(seed + i));
            controllers.add(r);
        }
        return controllers;
    }

    private static double[] score(Problem problem, List<Controller> controllers, Trial trial) {
        if (problem instanceof SingleProblem single)
            return new double[] { single.evaluate(controllers.get(0).copy(), trial) };
        Controller[] players = controllers.stream().map(Controller::copy).toArray(Controller[]::new);
        return ((GameProblem) problem).play(players, trial);
    }

    /** A small version of the problem so that the test stays quick. */
    private static Problem quick(String name) {
        Problem problem = (Problem) Components.create(Kind.PROBLEM, name);
        for (Components.Parameter p : Components.describe(problem.getClass()).parameters()) {
            if (p.name().equals("steps"))
                Components.set(problem, "steps", name.equals("Fireflies") ? "200" : "60");
            if (p.name().equals("episodes") || p.name().equals("worlds") || p.name().equals("nights"))
                Components.set(problem, p.name(), "2");
        }
        return problem;
    }

    @ParameterizedTest
    @MethodSource("problems")
    void evaluationIsRepeatable(String name) {
        double[] first = score(quick(name), randomControllers(quick(name), 1), new Trial(7));
        double[] second = score(quick(name), randomControllers(quick(name), 1), new Trial(7));
        assertArrayEquals(first, second, name + " must depend on the trial's random numbers only");
        for (double v : first)
            assertTrue(Double.isFinite(v), name + " returned " + v);
    }

    @ParameterizedTest
    @MethodSource("problems")
    void interfaceIsNamed(String name) {
        Problem problem = quick(name);
        assertEquals(problem.inputs(), problem.inputNames().length);
        assertEquals(problem.outputs(), problem.outputNames().length);
        if (problem instanceof GameProblem game && game.roles() != null)
            assertEquals(game.players(), game.roles().length);
    }

    @ParameterizedTest
    @MethodSource("problems")
    void replayRecordsPicturesAndDoesNotChangeTheScore(String name) {
        Trial silent = new Trial(3), recorded = new Trial(3, true);
        double[] plain = score(quick(name), randomControllers(quick(name), 2), silent);
        double[] drawn = score(quick(name), randomControllers(quick(name), 2), recorded);
        assertArrayEquals(plain, drawn, name + ": drawing must not influence the simulation");
        assertTrue(silent.frames().isEmpty());
        assertFalse(recorded.frames().isEmpty(), name + " should draw something");
        for (Scene scene : recorded.frames())
            assertFalse(scene.shapes().isEmpty());
        Json.read(Json.write(recorded.frames().get(recorded.frames().size() - 1).save()));
    }

    /**
     * A problem whose score depends on the random numbers of the trial has to say that it is noisy(); otherwise
     * survivors keep a score they were lucky with.
     */
    @Test
    void problemsAdmitThatTheyAreNoisy() {
        List<String> variants = new java.util.ArrayList<>(List.of("CartPole problem.episodes=4", "EmergencyExit problem.layout=RANDOM",
                "CartPole problem.task=SWING_UP problem.episodes=3"));
        for (Components.Description d : Components.all(Components.Kind.PROBLEM))
            variants.add(d.name());
        for (String variant : variants) {
            String[] parts = variant.split(" ");
            frevo.core.Experiment e = new frevo.core.Experiment();
            e.set("problem", parts[0]);
            for (int i = 1; i < parts.length; i++)
                e.set(parts[i].split("=")[0], parts[i].split("=")[1]);
            e.set("representation", "RecurrentNet");
            if (!(e.newProblem() instanceof SingleProblem problem))
                continue; // games are compared by playing, never by a stored score
            boolean varies = false;
            for (int c = 0; c < 10 && !varies; c++) {
                frevo.core.Representation r = e.newRepresentation();
                r.init(problem.inputs(), problem.outputs(), new java.util.Random(c));
                double first = ((SingleProblem) e.newProblem()).evaluate(r.copy(), new Trial(1));
                varies = first != ((SingleProblem) e.newProblem()).evaluate(r.copy(), new Trial(2));
            }
            assertEquals(varies, problem.noisy(), variant + (varies ? " depends on luck but does not say so"
                    : " says it is noisy but always gives the same score"));
        }
    }
}
