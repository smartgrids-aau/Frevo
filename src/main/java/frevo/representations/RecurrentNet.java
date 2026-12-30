package frevo.representations;

import java.util.Arrays;

import frevo.core.Info;
import frevo.core.Param;
import frevo.core.VectorRepresentation;
import static frevo.export.Model.*;
import frevo.export.Model.Var;
import frevo.export.Model;

@Info("Fully connected recurrent neural network, FREVO's 'fully meshed net'. Every hidden and output neuron listens "
        + "to all neurons including itself, so the network remembers. Weights and biases are evolved.")
public class RecurrentNet extends VectorRepresentation {

    public enum Activation {
        /** Smooth squashing into 0..1. */
        SIGMOID,
        /** Identity, clipped to 0..1. */
        LINEAR
    }

    @Param(value = "Number of hidden neurons.", min = 0)
    public int hidden = 5;

    @Param(value = "How often the network is updated per decision. More updates let a signal travel further through the network.", min = 1)
    public int iterations = 2;

    @Param("How a neuron turns its summed input into its output.")
    public Activation activation = Activation.SIGMOID;

    private double[] state, next; // outputs of all neurons, inputs first

    private int neurons() {
        return inputs() + hidden + outputs();
    }

    @Override
    protected int geneCount() {
        return (hidden + outputs()) * (neurons() + 1); // per neuron: a bias and a weight from every neuron
    }

    @Override
    protected int group(int gene) {
        return gene / (neurons() + 1);
    }

    @Override
    public double[] step(double[] inputs) {
        int n = neurons(), in = inputs();
        if (state == null) {
            state = new double[n];
            next = new double[n];
        }
        System.arraycopy(inputs, 0, state, 0, in);
        for (int iteration = 0; iteration < iterations; iteration++) {
            int g = 0;
            for (int neuron = in; neuron < n; neuron++) {
                double sum = genes[g++]; // bias
                for (int from = 0; from < n; from++)
                    sum += genes[g++] * state[from];
                next[neuron] = activation == Activation.SIGMOID ? sigmoid(sum) : Math.max(0, Math.min(1, sum));
            }
            System.arraycopy(next, in, state, in, n - in); // all neurons switch at the same time
        }
        return Arrays.copyOfRange(state, n - outputs(), n);
    }

    @Override
    public Model model() {
        int n = neurons(), in = inputs();
        Model m = new Model("RecurrentNet", in, outputs());
        m.note("A fully connected recurrent neural network: " + in + " inputs, " + hidden + " hidden neurons, "
                + outputs() + (outputs() == 1 ? " output" : " outputs") + ". 'neurons' holds the outputs of all of them and is the memory of the controller.");
        Var weights = m.table("weights", genes), neurons = m.state("neurons", n), fresh = m.local("fresh", n);
        Var total = m.local("total"), g = m.index("g"), k = m.index("k"), i = m.index("i"), round = m.index("round");
        m.add(loop(i, 0, in, set(at(neurons, i), in(i))),
                loop(round, 0, iterations,
                        set(g, num(0)),
                        loop(k, in, n,
                                set(total, at(weights, g)), next(g),
                                loop(i, 0, n, set(total, plus(get(total), times(at(weights, g), at(neurons, i)))), next(g)),
                                set(at(fresh, k), activation == Activation.SIGMOID ? logistic(get(total)) : clamp(get(total)))),
                        loop(k, in, n, set(at(neurons, k), at(fresh, k)))),
                loop(i, 0, outputs(), set(out(i), at(neurons, plus(num(n - outputs()), get(i))))));
        return m;
    }

    @Override
    public void reset() {
        if (state != null)
            Arrays.fill(state, 0);
    }
}
