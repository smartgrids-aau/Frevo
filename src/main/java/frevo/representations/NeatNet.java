package frevo.representations;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import frevo.core.Info;
import frevo.core.Json;
import frevo.core.Param;
import frevo.core.Representation;
import static frevo.export.Model.*;
import frevo.export.Model.Var;
import frevo.export.Model;

@Info("A neural network whose structure is evolved along with its weights (NEAT, Stanley & Miikkulainen 2002). "
        + "It starts with no hidden neurons - inputs wired straight to outputs - and grows neurons and connections "
        + "by mutation, so it only becomes as complex as the task demands. Best used with the NEAT method, "
        + "which protects new structure while it matures.")
public class NeatNet extends Representation {

    @Param(value = "Initial weights are drawn from -range..+range; weight mutations scale with it.", min = 0)
    public double range = 2.0;

    @Param(value = "Probability of each weight to change in a mutation.", min = 0, max = 1)
    public double mutationRate = 0.8;

    @Param(value = "Probability that a mutation adds a connection.", min = 0, max = 1)
    public double addConnection = 0.15;

    @Param(value = "Probability that a mutation adds a neuron by splitting a connection.", min = 0, max = 1)
    public double addNeuron = 0.05;

    @Param("Allow connections that lead backwards. They give the network memory; without them it is purely reactive.")
    public boolean recurrent = false;

    private static final double WEIGHT_LIMIT = 8, SLOPE = 4.9;

    /**
     * A connection gene. Connections are identified by the neurons they
     * join, which plays the role of NEAT's innovation number: the same
     * structural change gets the same identity in every genome, so genomes can
     * be lined up gene by gene.
     */
    private static final class Link {
        final long from, to;
        double weight;
        boolean enabled = true;

        Link(long from, long to, double weight) {
            this.from = from;
            this.to = to;
            this.weight = weight;
        }

        Link copy() {
            Link l = new Link(from, to, weight);
            l.enabled = enabled;
            return l;
        }

        String key() {
            return from + ">" + to;
        }
    }

    /** Hidden neurons: identity → depth between the inputs (0) and the outputs (1). */
    private Map<Long, Double> hidden = new LinkedHashMap<>();
    /** All connections in the order they appeared in this lineage. */
    private Map<String, Link> links = new LinkedHashMap<>();

    // The network built from the genes; rebuilt after every change.
    private long[] order; // identities of all neurons: inputs, bias, then hidden and outputs by depth
    private int[][] sources; // for each neuron the indices of the neurons it listens to
    private double[][] weights;
    private boolean[][] backwards; // connection reads last step's value
    private double[] values, previous;

    // Neuron identities: inputs 0..I-1, bias I, outputs I+1..I+O, hidden neurons above 2^50.
    private long bias() {
        return inputs();
    }

    private long output(int o) {
        return inputs() + 1 + o;
    }

    private double depth(long neuron) {
        if (neuron <= bias())
            return 0;
        if (neuron <= output(outputs() - 1))
            return 1;
        return hidden.get(neuron);
    }

    /** Identity of the neuron created by the n-th split of the connection from → to; the same in every genome. */
    private static long splitIdentity(long from, long to, int n) {
        long z = from * 0x9E3779B97F4A7C15L + to * 0xC2B2AE3D27D4EB4FL + n + 0x165667B19E3779F9L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return ((z ^ (z >>> 31)) & ((1L << 50) - 1)) + (1L << 50); // exact in a JSON number
    }

    // ---------------------------------------------------------------- genome

    @Override
    protected void randomize(Random random) {
        hidden = new LinkedHashMap<>();
        links = new LinkedHashMap<>();
        for (int o = 0; o < outputs(); o++)
            for (long from = 0; from <= bias(); from++)
                add(new Link(from, output(o), (2 * random.nextDouble() - 1) * range));
        order = null;
    }

    private void add(Link link) {
        links.put(link.key(), link);
    }

    @Override
    protected void vary(Random random, double strength) {
        double rate = rate(mutationRate);
        for (Link link : links.values()) {
            if (random.nextDouble() >= rate)
                continue;
            if (random.nextDouble() < 0.9)
                link.weight += random.nextGaussian() * strength * range; // nudge
            else
                link.weight = (2 * random.nextDouble() - 1) * range; // start over
            link.weight = Math.max(-WEIGHT_LIMIT, Math.min(WEIGHT_LIMIT, link.weight));
        }
        if (random.nextDouble() < addConnection)
            addConnection(random);
        if (random.nextDouble() < addNeuron)
            addNeuron(random);
        order = null;
    }

    private void addConnection(Random random) {
        List<Long> all = new ArrayList<>();
        for (long n = 0; n <= output(outputs() - 1); n++)
            all.add(n);
        all.addAll(hidden.keySet());
        for (int attempt = 0; attempt < 20; attempt++) {
            long from = all.get(random.nextInt(all.size())), to = all.get(random.nextInt(all.size()));
            if (to <= bias() || (!recurrent && depth(from) >= depth(to)))
                continue; // nothing leads into an input; no backward connections unless allowed
            Link existing = links.get(from + ">" + to);
            if (existing == null) {
                add(new Link(from, to, (2 * random.nextDouble() - 1) * range));
                return;
            }
            if (!existing.enabled) {
                existing.enabled = true;
                return;
            }
        }
    }

    /** Splits a connection: a → b becomes a → new → b. The new neuron first leaves the behaviour almost unchanged. */
    private void addNeuron(Random random) {
        List<Link> candidates = new ArrayList<>();
        for (Link l : links.values())
            if (l.enabled && l.from != bias())
                candidates.add(l);
        if (candidates.isEmpty())
            return;
        Link old = candidates.get(random.nextInt(candidates.size()));
        int n = 0;
        long neuron = splitIdentity(old.from, old.to, n);
        while (hidden.containsKey(neuron))
            neuron = splitIdentity(old.from, old.to, ++n);
        double middle = (depth(old.from) + depth(old.to)) / 2;
        if (depth(old.from) >= depth(old.to)) // a backward connection: keep the new neuron on its far side
            middle = Math.min(0.999, depth(old.from) + (1 - depth(old.from)) / 2);
        if (middle <= 0 || middle >= 1)
            return;
        old.enabled = false;
        hidden.put(neuron, middle);
        add(new Link(old.from, neuron, 1));
        add(new Link(neuron, old.to, old.weight));
    }

    /**
     * NEAT crossover. Genes both parents have are taken from either at
     * random; genes only one parent has come from the fitter parent, or from
     * both if they are equally fit.
     */
    @Override
    protected void recombine(Representation other, Random random) {
        NeatNet mate = (NeatNet) other;
        boolean equal = !isEvaluated() || !mate.isEvaluated() || fitness() == mate.fitness();
        NeatNet fitter = equal || fitness() > mate.fitness() ? this : mate;
        NeatNet weaker = fitter == this ? mate : this;

        Map<String, Link> child = new LinkedHashMap<>();
        for (Link gene : fitter.links.values()) {
            Link twin = weaker.links.get(gene.key());
            Link pick = (twin != null && random.nextBoolean() ? twin : gene).copy();
            if (twin != null && (!gene.enabled || !twin.enabled))
                pick.enabled = random.nextDouble() >= 0.75; // a gene disabled in a parent mostly stays disabled
            child.put(pick.key(), pick);
        }
        if (equal)
            for (Link gene : weaker.links.values())
                child.putIfAbsent(gene.key(), gene.copy());

        Map<Long, Double> neurons = new LinkedHashMap<>();
        for (Link l : child.values())
            for (long n : new long[] { l.from, l.to })
                if (n > output(outputs() - 1))
                    neurons.put(n, hidden.containsKey(n) ? hidden.get(n) : mate.hidden.get(n));
        hidden = neurons;
        links = child;
        order = null;
    }

    /**
     * NEAT's compatibility distance: the share of genes without a partner
     * plus 0.4 times the mean weight difference of the genes both have.
     */
    @Override
    public double distance(Representation other) {
        NeatNet mate = (NeatNet) other;
        int matching = 0, alone = 0;
        double weightDifference = 0;
        for (Link gene : links.values()) {
            Link twin = mate.links.get(gene.key());
            if (twin == null) {
                alone++;
            } else {
                matching++;
                weightDifference += Math.abs(gene.weight - twin.weight);
            }
        }
        alone += mate.links.size() - matching;
        int larger = Math.max(links.size(), mate.links.size());
        double size = larger < 20 ? 1 : larger; // small genomes are not normalised, as in the original
        return alone / size + 0.4 * (matching == 0 ? 0 : weightDifference / matching);
    }

    @Override
    public Representation copy() {
        NeatNet copy = (NeatNet) blank();
        copy.hidden = new LinkedHashMap<>(hidden);
        for (Link l : links.values())
            copy.add(l.copy());
        copy.setFitness(fitness());
        return copy;
    }

    @Override
    public Object save() {
        List<Object> neurons = new ArrayList<>(), connections = new ArrayList<>();
        hidden.forEach((id, depth) -> neurons.add(List.of(id, depth)));
        for (Link l : links.values())
            connections.add(List.of(l.from, l.to, l.weight, l.enabled));
        return Json.object("neurons", neurons, "connections", connections);
    }

    @Override
    public void load(Object genome) {
        Map<String, Object> data = Json.map(genome);
        hidden = new LinkedHashMap<>();
        links = new LinkedHashMap<>();
        for (Object n : Json.list(data.get("neurons")))
            hidden.put((long) Json.number(Json.list(n).get(0)), Json.number(Json.list(n).get(1)));
        for (Object c : Json.list(data.get("connections"))) {
            List<Object> l = Json.list(c);
            Link link = new Link((long) Json.number(l.get(0)), (long) Json.number(l.get(1)), Json.number(l.get(2)));
            link.enabled = (Boolean) l.get(3);
            add(link);
        }
        order = null;
    }

    // --------------------------------------------------------------- network

    private void build() {
        List<Long> neurons = new ArrayList<>();
        for (long n = 0; n <= bias(); n++)
            neurons.add(n);
        List<Long> computed = new ArrayList<>(hidden.keySet());
        for (int o = 0; o < outputs(); o++)
            computed.add(output(o));
        computed.sort(Comparator.comparingDouble(this::depth)); // stable: outputs stay in order
        neurons.addAll(computed);

        order = neurons.stream().mapToLong(Long::longValue).toArray();
        Map<Long, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < order.length; i++)
            index.put(order[i], i);
        List<List<Link>> incoming = new ArrayList<>();
        for (int i = 0; i < order.length; i++)
            incoming.add(new ArrayList<>());
        for (Link l : links.values())
            if (l.enabled)
                incoming.get(index.get(l.to)).add(l);

        sources = new int[order.length][];
        weights = new double[order.length][];
        backwards = new boolean[order.length][];
        for (int i = 0; i < order.length; i++) {
            List<Link> in = incoming.get(i);
            sources[i] = new int[in.size()];
            weights[i] = new double[in.size()];
            backwards[i] = new boolean[in.size()];
            for (int k = 0; k < in.size(); k++) {
                sources[i][k] = index.get(in.get(k).from);
                weights[i][k] = in.get(k).weight;
                backwards[i][k] = sources[i][k] >= i; // from a neuron computed later (or itself)
            }
        }
        values = new double[order.length];
        previous = new double[order.length];
    }

    @Override
    public double[] step(double[] inputs) {
        if (order == null)
            build();
        int in = inputs();
        System.arraycopy(values, 0, previous, 0, values.length);
        System.arraycopy(inputs, 0, values, 0, in);
        values[in] = 1; // the bias
        for (int i = in + 1; i < order.length; i++) {
            double sum = 0;
            for (int k = 0; k < sources[i].length; k++)
                sum += weights[i][k] * (backwards[i][k] ? previous : values)[sources[i][k]];
            values[i] = 1 / (1 + Math.exp(-SLOPE * sum));
        }
        // Outputs have depth 1 and therefore come last, in their own order.
        return Arrays.copyOfRange(values, order.length - outputs(), order.length);
    }

    @Override
    public Model model() {
        if (order == null)
            build();
        int n = order.length, in = inputs(), count = 0;
        for (int[] s : sources)
            count += s.length;
        int[] first = new int[n + 1], source = new int[count];
        double[] weight = new double[count];
        for (int i = 0, k = 0; i < n; i++) {
            first[i] = k;
            for (int j = 0; j < sources[i].length; j++, k++) {
                source[k] = sources[i][j] + (backwards[i][j] ? n : 0); // the second half of 'values' is the last step
                weight[k] = weights[i][j];
            }
            first[i + 1] = k;
        }
        Model m = new Model("NeatNet", in, outputs());
        m.note("A neural network whose structure was evolved (NEAT): " + hidden.size() + " hidden neurons, " + count
                + " connections. Neuron i listens to the connections first[i] .. first[i + 1] - 1. 'values' holds the "
                + "outputs of all neurons, followed by their outputs of the step before for connections that lead backwards.");
        Var firsts = m.table("first", first), from = m.table("source", source), w = m.table("weight", weight);
        Var values = m.state("values", 2 * n), total = m.local("total"), i = m.index("i"), k = m.index("k");
        m.add(loop(i, 0, n, set(at(values, plus(num(n), get(i))), at(values, i))),
                loop(i, 0, in, set(at(values, i), in(i))),
                set(at(values, in), num(1.0)), // the bias
                loop(i, in + 1, n,
                        set(total, num(0.0)),
                        loop(k, at(firsts, i), at(firsts, plus(get(i), num(1))),
                                set(total, plus(get(total), times(at(w, k), at(values, at(from, k)))))),
                        set(at(values, i), over(num(1.0), plus(num(1.0), call("exp", times(num(-SLOPE), get(total))))))),
                loop(i, 0, outputs(), set(out(i), at(values, plus(num(n - outputs()), get(i))))));
        return m;
    }

    @Override
    public void reset() {
        if (order != null) {
            Arrays.fill(values, 0);
            Arrays.fill(previous, 0);
        }
    }

    @Override
    public String summary() {
        long active = links.values().stream().filter(l -> l.enabled).count();
        return "NeatNet, " + hidden.size() + " hidden neurons, " + active + " connections";
    }
}
