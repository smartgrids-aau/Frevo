package frevo.representations;

import frevo.core.Info;
import frevo.core.Param;
import frevo.core.VectorRepresentation;
import static frevo.export.Model.*;
import frevo.export.Model.Var;
import frevo.export.Model;

@Info("Layered neural network without memory: inputs, any number of hidden layers, outputs. "
        + "Weights and biases are evolved; the structure is fixed.")
public class FeedForwardNet extends VectorRepresentation {

    @Param("Neurons per hidden layer, separated by commas, e.g. '5' or '8,8'. Empty for no hidden layer.")
    public String hidden = "5";

    private int[] layers; // neurons per layer, inputs first
    private double[][] values; // activations per layer

    /** Layer sizes including the input and the output layer. */
    private int[] layers() {
        if (layers == null) {
            String[] parts = hidden.isBlank() ? new String[0] : hidden.split(",");
            layers = new int[parts.length + 2];
            layers[0] = inputs();
            for (int i = 0; i < parts.length; i++)
                layers[i + 1] = Integer.parseInt(parts[i].trim());
            layers[layers.length - 1] = outputs();
            values = new double[layers.length][];
            for (int i = 0; i < layers.length; i++)
                values[i] = new double[layers[i]];
        }
        return layers;
    }

    @Override
    protected int geneCount() {
        int[] l = layers();
        int count = 0;
        for (int i = 1; i < l.length; i++)
            count += l[i] * (l[i - 1] + 1); // weights from the previous layer plus a bias
        return count;
    }

    /** All genes of one neuron (its bias and incoming weights) stay together in a crossover. */
    @Override
    protected int group(int gene) {
        int[] l = layers();
        int neuron = 0;
        for (int i = 1; i < l.length; i++) {
            int perNeuron = l[i - 1] + 1;
            if (gene < l[i] * perNeuron)
                return neuron + gene / perNeuron;
            gene -= l[i] * perNeuron;
            neuron += l[i];
        }
        return neuron;
    }

    @Override
    public double[] step(double[] inputs) {
        int[] l = layers();
        System.arraycopy(inputs, 0, values[0], 0, l[0]);
        int g = 0;
        for (int layer = 1; layer < l.length; layer++) {
            double[] from = values[layer - 1], to = values[layer];
            for (int n = 0; n < to.length; n++) {
                double sum = genes[g++]; // bias
                for (double v : from)
                    sum += genes[g++] * v;
                to[n] = sigmoid(sum);
            }
        }
        return values[l.length - 1].clone();
    }

    @Override
    public Model model() {
        int[] l = layers();
        int neurons = java.util.Arrays.stream(l).sum();
        Model m = new Model("FeedForwardNet", inputs(), outputs());
        m.note("A layered neural network, " + hidden.replace(" ", "") + " hidden neurons. For every neuron 'weights' holds its "
                + "bias followed by the weights from the layer before.");
        Var weights = m.table("weights", genes), values = m.local("values", neurons), total = m.local("total");
        Var g = m.index("g"), n = m.index("n"), i = m.index("i");
        m.add(loop(i, 0, l[0], set(at(values, i), in(i))), set(g, num(0)));
        int from = 0; // where the layer before starts in 'values'
        for (int layer = 1; layer < l.length; layer++) {
            int to = from + l[layer - 1];
            m.add(loop(n, 0, l[layer],
                    set(total, at(weights, g)), next(g),
                    loop(i, 0, l[layer - 1],
                            set(total, plus(get(total), times(at(weights, g), at(values, plus(num(from), get(i)))))), next(g)),
                    set(at(values, plus(num(to), get(n))), logistic(get(total)))));
            from = to;
        }
        m.add(loop(i, 0, outputs(), set(out(i), at(values, plus(num(from), get(i))))));
        return m;
    }

    @Override
    public void reset() {
        // no memory
    }
}
