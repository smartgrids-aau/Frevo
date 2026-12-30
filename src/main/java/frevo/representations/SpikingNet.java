package frevo.representations;

import java.util.Arrays;

import frevo.core.Info;
import frevo.core.Param;
import frevo.core.VectorRepresentation;
import static frevo.export.Model.*;
import frevo.export.Model.Var;
import frevo.export.Model;

@Info("Spiking neural network with one hidden layer of leaky integrate-and-fire neurons. Neurons collect their input "
        + "in a membrane potential and emit a spike when it crosses a threshold; the output is the recent firing rate. "
        + "The potentials carry information from one decision to the next. After the master thesis of Stella Pavlovic (2025).")
public class SpikingNet extends VectorRepresentation {

    @Param(value = "Number of hidden neurons.", min = 1)
    public int hidden = 5;

    @Param(value = "Simulation steps of the network per decision.", min = 1)
    public int steps = 10;

    @Param(value = "Share of the membrane potential that is kept from one step to the next (the leak).", min = 0, max = 1)
    public double beta = 0.8;

    @Param(value = "Membrane potential above which a neuron fires.", min = 0)
    public double threshold = 0.6;

    @Param(value = "Smoothing of the output: share of the previous firing rate kept per step.", min = 0, max = 1)
    public double filterDecay = 0.8;

    @Param("Let hidden neurons also listen to each other's spikes. Adds memory that outlasts the membrane potentials: "
            + "on the memory task TMaze 16 of 20 runs solve it with, none without. Costs a little on tasks without memory.")
    public boolean recurrent = false;

    private double[] hiddenPotential, outputPotential, hiddenSpikes, lastSpikes, rate;

    private int hiddenFanIn() {
        return inputs() + 1 + (recurrent ? hidden : 0); // bias, inputs, and the other hidden neurons if recurrent
    }

    @Override
    protected int geneCount() {
        return hidden * hiddenFanIn() + outputs() * (hidden + 1);
    }

    @Override
    protected int group(int gene) {
        int hiddenGenes = hidden * hiddenFanIn();
        return gene < hiddenGenes ? gene / hiddenFanIn() : hidden + (gene - hiddenGenes) / (hidden + 1);
    }

    @Override
    public double[] step(double[] inputs) {
        if (rate == null) {
            hiddenPotential = new double[hidden];
            hiddenSpikes = new double[hidden];
            lastSpikes = new double[hidden];
            outputPotential = new double[outputs()];
            rate = new double[outputs()];
        }
        // The input does not change during a decision, so its share of the drive is computed once.
        double[] drive = new double[hidden];
        int fanIn = hiddenFanIn();
        for (int h = 0; h < hidden; h++) {
            int g = h * fanIn;
            double sum = genes[g++];
            for (double input : inputs)
                sum += genes[g++] * input;
            drive[h] = sum;
        }
        int outputGenes = hidden * fanIn;
        for (int step = 0; step < steps; step++) {
            System.arraycopy(hiddenSpikes, 0, lastSpikes, 0, hidden);
            for (int h = 0; h < hidden; h++) {
                double sum = drive[h];
                if (recurrent) {
                    int g = h * fanIn + 1 + inputs.length;
                    for (int k = 0; k < hidden; k++)
                        sum += genes[g + k] * lastSpikes[k];
                }
                hiddenSpikes[h] = fire(hiddenPotential, h, sigmoid(sum));
            }
            int g = outputGenes;
            for (int o = 0; o < rate.length; o++) {
                double sum = genes[g++];
                for (int h = 0; h < hidden; h++)
                    sum += genes[g++] * hiddenSpikes[h];
                double spike = fire(outputPotential, o, sigmoid(sum));
                rate[o] = filterDecay * rate[o] + (1 - filterDecay) * spike;
            }
        }
        return rate.clone();
    }

    /** Leaky integrate-and-fire: integrate the input, fire above the threshold, then subtract the threshold. */
    private double fire(double[] potential, int index, double input) {
        potential[index] = beta * potential[index] + input;
        if (potential[index] <= threshold)
            return 0;
        potential[index] -= threshold;
        return 1;
    }

    @Override
    public Model model() {
        int in = inputs(), out = outputs(), fanIn = hiddenFanIn();
        Model m = new Model("SpikingNet", in, out);
        m.note("A spiking neural network: " + hidden + " hidden and " + out + " output neurons of the leaky "
                + "integrate-and-fire kind, simulated for " + steps + " steps per decision. The potentials and the "
                + "firing rates are the memory of the controller.");
        Var weights = m.table("weights", java.util.Arrays.copyOf(genes, hidden * fanIn + out * (hidden + 1)));
        Var potential = m.state("potential", hidden), outPotential = m.state("output_potential", out);
        Var spikes = m.state("spikes", hidden), rate = m.state("rate", out);
        Var drive = m.local("drive", hidden), total = m.local("total"), spike = m.local("spike");
        Var before = recurrent ? m.local("before", hidden) : null; // the spikes of the step before
        Var g = m.index("g"), h = m.index("h"), i = m.index("i"), o = m.index("o"), t = m.index("t");

        // The inputs do not change during a decision: their share of the drive is computed once.
        m.add(loop(h, 0, hidden,
                set(g, times(get(h), num(fanIn))),
                set(total, at(weights, g)), next(g),
                loop(i, 0, in, set(total, plus(get(total), times(at(weights, g), in(i)))), next(g)),
                set(at(drive, h), get(total))));

        java.util.List<Stmt> hiddenNeuron = new java.util.ArrayList<>();
        hiddenNeuron.add(set(total, at(drive, h)));
        if (recurrent) {
            hiddenNeuron.add(set(g, plus(times(get(h), num(fanIn)), num(1 + in))));
            hiddenNeuron.add(loop(i, 0, hidden, set(total, plus(get(total), times(at(weights, g), at(before, i)))), next(g)));
        }
        hiddenNeuron.add(set(at(potential, h), plus(times(num(beta), at(potential, h)), logistic(get(total)))));
        hiddenNeuron.add(when(greater(at(potential, h), num(threshold)),
                java.util.List.of(set(at(potential, h), minus(at(potential, h), num(threshold))), set(at(spikes, h), num(1.0))),
                java.util.List.of(set(at(spikes, h), num(0.0)))));

        java.util.List<Stmt> simulation = new java.util.ArrayList<>();
        if (recurrent)
            simulation.add(loop(h, 0, hidden, set(at(before, h), at(spikes, h))));
        simulation.add(new Loop(h, num(0), num(hidden), hiddenNeuron));
        simulation.add(set(g, num(hidden * fanIn)));
        simulation.add(loop(o, 0, out,
                set(total, at(weights, g)), next(g),
                loop(h, 0, hidden, set(total, plus(get(total), times(at(weights, g), at(spikes, h)))), next(g)),
                set(at(outPotential, o), plus(times(num(beta), at(outPotential, o)), logistic(get(total)))),
                when(greater(at(outPotential, o), num(threshold)),
                        java.util.List.of(set(at(outPotential, o), minus(at(outPotential, o), num(threshold))),
                                set(spike, num(1.0))),
                        java.util.List.of(set(spike, num(0.0)))),
                set(at(rate, o), plus(times(num(filterDecay), at(rate, o)), times(num(1 - filterDecay), get(spike))))));
        m.add(new Loop(t, num(0), num(steps), simulation),
                loop(o, 0, out, set(out(o), at(rate, o))));
        return m;
    }

    @Override
    public void reset() {
        if (rate != null) {
            Arrays.fill(hiddenPotential, 0);
            Arrays.fill(outputPotential, 0);
            Arrays.fill(hiddenSpikes, 0);
            Arrays.fill(rate, 0);
        }
    }
}
