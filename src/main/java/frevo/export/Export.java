package frevo.export;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import frevo.core.Controller;
import frevo.core.Problem;
import frevo.core.Representation;
import frevo.core.Results;
import frevo.core.SingleProblem;
import frevo.core.Trial;
import frevo.export.Generator.Language;

/**
 * Exports an evolved controller as source code, ready to be put on a robot,
 * a microcontroller or into a game.
 *
 * <p>The way from FREVO to the target is checked twice. When the code is
 * generated, the controller's {@link Model} is run next to the controller
 * itself; they must agree. And the generated code carries a self test: a
 * short recording of inputs with the outputs it must produce, to be run once
 * on the target.
 */
public final class Export {

    private static final int OBSERVED_STEPS = 24, RANDOM_STEPS = 16;

    private Export() {
    }

    /**
     * The generated code.
     *
     * @param precisionLoss largest difference between the outputs calculated
     *                      with the precision of the target language and
     *                      FREVO's own, over the recording of the self test
     */
    public record Code(Language language, String file, String source, int selfTestSteps, double precisionLoss) {
    }

    /** Exports a stored candidate; the self test uses what its sensors saw in a replay of its problem. */
    public static Code code(Results.Run run, Results.Candidate candidate, Language language) {
        Problem problem = run.experiment().newProblem();
        String origin = "Evolved for the problem " + run.experiment().componentName(frevo.core.Components.Kind.PROBLEM)
                + " (experiment '" + run.experiment().name + "', generation " + candidate.generation() + ", fitness "
                + String.format(java.util.Locale.ROOT, "%.5g", candidate.fitness()) + ").";
        return code(candidate.representation(), language, origin, problem.inputNames(), problem.outputNames(), observe(
                run, candidate, OBSERVED_STEPS));
    }

    /**
     * Exports a controller.
     *
     * @param observed inputs the controller has met in its problem, one row
     *                 per step; may be empty. The self test replays them,
     *                 followed by some random inputs.
     */
    public static Code code(Representation controller, Language language, String origin, String[] inputNames,
            String[] outputNames, double[][] observed) {
        Model model = controller.model();
        double[][] inputs = selfTestInputs(model.inputs, observed);

        // The model has to compute what the controller computes.
        Controller original = controller.copy();
        original.reset();
        double[][] exact = new Simulator(model, false).run(inputs);
        for (int step = 0; step < inputs.length; step++) {
            double[] expected = original.step(inputs[step]);
            for (int o = 0; o < expected.length; o++)
                if (Math.abs(expected[o] - exact[step][o]) > 1e-9)
                    throw new IllegalStateException("The model of " + controller.getClass().getSimpleName()
                            + " does not compute what its step() computes (output " + o + " in step " + step + ": "
                            + exact[step][o] + " instead of " + expected[o] + "). This is an error in its model().");
        }

        double[][] outputs;
        if (language.fixed()) {
            Simulator fixed = Simulator.fixedPoint(model);
            outputs = fixed.run(inputs);
            if (fixed.overflowed())
                throw new IllegalStateException("This controller does not fit into fixed-point numbers: a weight or a "
                        + "product is outside the range of -32768 to 32768. Export it for a language with floating point "
                        + "instead.");
        } else {
            outputs = language.singlePrecision() ? new Simulator(model, true).run(inputs) : exact;
        }
        double loss = 0;
        for (int step = 0; step < inputs.length; step++)
            for (int o = 0; o < outputs[step].length; o++)
                loss = Math.max(loss, Math.abs(outputs[step][o] - exact[step][o]));
        if (loss > 1e-3 && language.fixed())
            model.note("Note: fixed-point arithmetic changes the outputs of this controller by up to "
                    + String.format(java.util.Locale.ROOT, "%.2g", loss) + " during the self test (resolution 0.000015, "
                    + "rounding in every multiplication, a threshold crossed by a hair). The self test expects the "
                    + "fixed-point values.");
        else if (loss > 1e-3)
            model.note("Note: this language calculates with single precision, and for this controller that makes a "
                    + "visible difference (up to " + String.format(java.util.Locale.ROOT, "%.2g", loss)
                    + " in an output during the self test): somewhere a value lands on the other side of a threshold. "
                    + "The self test expects the single-precision values.");

        String source = Generator.generate(model, language, new Generator.Info(origin, inputNames, outputNames),
                new Generator.Recording(inputs, outputs));
        return new Code(language, language.file, source, inputs.length, loss);
    }

    private static double[][] selfTestInputs(int width, double[][] observed) {
        List<double[]> rows = new ArrayList<>();
        for (int i = 0; i < Math.min(OBSERVED_STEPS, observed.length); i++)
            rows.add(observed[i].clone());
        Random random = new Random(20170428); // some inputs the problem may never have produced
        for (int i = 0; i < RANDOM_STEPS; i++) {
            double[] row = new double[width];
            for (int k = 0; k < width; k++)
                row[k] = Math.round((random.nextDouble() * 2 - 1) * 1000) / 1000.0;
            rows.add(row);
        }
        return rows.toArray(new double[0][]);
    }

    /**
     * What the arithmetic of the target does to the controller's performance: the fitness the controller reaches in
     * its problem, as it is and as the generated code would compute it (fixed point or single precision), averaged
     * over a number of trials with the same random conditions. Only for problems that score one candidate.
     *
     * @return {original, exported}, or null if the problem is a game
     */
    public static double[] performance(Results.Run run, Results.Candidate candidate, Language language, int trials) {
        Problem problem = run.experiment().newProblem();
        if (!(problem instanceof SingleProblem))
            return null;
        Representation original = candidate.representation();
        Model model = original.model();
        double[] sums = new double[2];
        for (int t = 0; t < trials; t++) {
            long seed = 0xE5B0 + t;
            sums[0] += ((SingleProblem) run.experiment().newProblem()).evaluate(original.copy(), new Trial(seed));
            sums[1] += ((SingleProblem) run.experiment().newProblem()).evaluate(new Simulated(model, language), new Trial(
                    seed));
        }
        return new double[] { sums[0] / trials, sums[1] / trials };
    }

    /** The model run by the simulator with the arithmetic of a language, as a controller. */
    private static final class Simulated implements Controller {
        private final Model model;
        private final Language language;
        private final Simulator simulator;

        Simulated(Model model, Language language) {
            this.model = model;
            this.language = language;
            this.simulator = language.fixed() ? Simulator.fixedPoint(model) : new Simulator(model, language
                    .singlePrecision());
        }

        @Override
        public double[] step(double[] inputs) {
            return simulator.step(inputs).clone();
        }

        @Override
        public void reset() {
            simulator.reset();
        }

        @Override
        public Controller copy() {
            return new Simulated(model, language);
        }
    }

    // ------------------------------------------------- watching a controller

    /**
     * What the sensors of a candidate deliver in a replay of its problem: one
     * row of inputs per step, at most {@code steps} rows.
     */
    public static double[][] observe(Results.Run run, Results.Candidate candidate, int steps) {
        List<List<double[]>> recordings = new ArrayList<>();
        List<Controller> players = new ArrayList<>();
        for (Controller c : Results.players(run, candidate))
            players.add(c == candidate.representation() ? new Recorder(c, recordings, steps) : c);
        try {
            Results.replay(run.experiment(), players, 1);
        } catch (RuntimeException e) {
            return new double[0][]; // the self test works with random inputs alone
        }
        List<double[]> longest = List.of();
        for (List<double[]> r : recordings)
            if (r.size() > longest.size())
                longest = r;
        return longest.toArray(new double[0][]);
    }

    /** Passes everything on to a controller and notes the inputs. Every copy keeps its own notes. */
    private static final class Recorder implements Controller {
        private final Controller inner;
        private final List<List<double[]>> all;
        private final List<double[]> mine = new ArrayList<>();

        private final int limit;

        Recorder(Controller inner, List<List<double[]>> all, int limit) {
            this.inner = inner;
            this.all = all;
            this.limit = limit;
            all.add(mine);
        }

        @Override
        public double[] step(double[] inputs) {
            if (mine.size() < limit)
                mine.add(inputs.clone());
            return inner.step(inputs);
        }

        @Override
        public void reset() {
            inner.reset();
        }

        @Override
        public Controller copy() {
            return new Recorder(inner.copy(), all, limit);
        }
    }
}
