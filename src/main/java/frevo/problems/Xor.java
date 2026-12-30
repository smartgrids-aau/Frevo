package frevo.problems;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("The exclusive-or function: the smallest task that needs a hidden neuron. A quick check that evolution works.")
public class Xor extends SingleProblem {

    private static final double[][] CASES = { { 0, 0, 0 }, { 0, 1, 1 }, { 1, 0, 1 }, { 1, 1, 0 } };

    @Override
    public int inputs() {
        return 2;
    }

    @Override
    public int outputs() {
        return 1;
    }

    /** 0 is perfect; the fitness is the negative mean squared error over the four cases. */
    @Override
    public double maxFitness() {
        return -0.001;
    }

    @Override
    public String[] inputNames() {
        return new String[] { "a", "b" };
    }

    @Override
    public String[] outputNames() {
        return new String[] { "a xor b" };
    }

    @Override
    public double evaluate(Controller controller, Trial trial) {
        double error = 0;
        for (double[] c : CASES) {
            controller.reset();
            double out = controller.step(new double[] { c[0], c[1] })[0];
            error += (out - c[2]) * (out - c[2]);
            if (trial.recording()) {
                trial.frame(0, 0, 100, 40).color("#888").text(50, 12, 6, (int) c[0] + " xor " + (int) c[1])
                        .color(Math.abs(out - c[2]) < 0.5 ? "#2a9d5c" : "#d1495b")
                        .text(50, 28, 9, String.format("%.3f", out)).caption("expected " + (int) c[2]);
            }
        }
        trial.framesPerSecond(1);
        return -error / CASES.length;
    }
}
