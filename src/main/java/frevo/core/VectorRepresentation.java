package frevo.core;

import java.util.Arrays;
import java.util.Random;

/**
 * A representation whose genome is a fixed-length vector of real numbers,
 * typically the weights and biases of a neural network with a fixed
 * structure. Variation is implemented here once; a subclass only says how
 * many genes it needs and how to compute outputs from them.
 */
public abstract class VectorRepresentation extends Representation {

    @Param(value = "Initial genes are drawn uniformly from -range..+range; mutations scale with it.", min = 0)
    public double range = 2.0;

    @Param(value = "Probability of each gene to change in a mutation.", min = 0, max = 1)
    public double mutationRate = 1.0;

    /** The genome. */
    protected double[] genes;

    /** Number of genes for the current interface and settings. */
    protected abstract int geneCount();

    /**
     * Genes with the same group number travel together in a crossover, e.g. all
     * incoming weights of one neuron. By default every gene is its own group.
     */
    protected int group(int gene) {
        return gene;
    }

    /** Called whenever the genes changed, in case the subclass caches something derived from them. */
    protected void genesChanged() {
    }

    /** Direct access for methods that work on real vectors (evolution strategies). */
    public final double[] genes() {
        return genes;
    }

    /** Replaces the genome; the candidate counts as not evaluated afterwards. */
    public final void setGenes(double[] values) {
        if (values.length != geneCount())
            throw new IllegalArgumentException(values.length + " genes given, " + geneCount() + " needed");
        genes = values.clone();
        setFitness(Double.NaN);
        genesChanged();
    }

    @Override
    protected void randomize(Random random) {
        genes = new double[geneCount()];
        for (int i = 0; i < genes.length; i++)
            genes[i] = (2 * random.nextDouble() - 1) * range;
        genesChanged();
    }

    /** Adds Gaussian noise with standard deviation strength × range to a share of the genes. */
    @Override
    protected void vary(Random random, double strength) {
        boolean changed = false;
        double rate = rate(mutationRate);
        for (int i = 0; i < genes.length; i++) {
            if (random.nextDouble() < rate) {
                genes[i] += random.nextGaussian() * strength * range;
                changed = true;
            }
        }
        if (!changed && genes.length > 0) // a mutation must mutate
            genes[random.nextInt(genes.length)] += random.nextGaussian() * strength * range;
        genesChanged();
    }

    /** Uniform crossover over gene groups: each group comes from the other parent with probability one half. */
    @Override
    protected void recombine(Representation other, Random random) {
        double[] theirs = ((VectorRepresentation) other).genes;
        int lastGroup = Integer.MIN_VALUE;
        boolean take = false;
        for (int i = 0; i < genes.length; i++) {
            int g = group(i);
            if (g != lastGroup) {
                take = random.nextBoolean();
                lastGroup = g;
            }
            if (take)
                genes[i] = theirs[i];
        }
        genesChanged();
    }

    /** Mean absolute gene difference, relative to the range. */
    @Override
    public double distance(Representation other) {
        double[] theirs = ((VectorRepresentation) other).genes;
        double sum = 0;
        for (int i = 0; i < genes.length; i++)
            sum += Math.abs(genes[i] - theirs[i]);
        return genes.length == 0 ? 0 : sum / genes.length / (range > 0 ? range : 1);
    }

    @Override
    public Representation copy() {
        VectorRepresentation copy = (VectorRepresentation) blank();
        copy.genes = genes.clone();
        copy.setFitness(fitness());
        copy.genesChanged();
        return copy;
    }

    @Override
    public Object save() {
        return genes;
    }

    @Override
    public void load(Object genome) {
        genes = Json.doubles(genome);
        if (genes.length != geneCount())
            throw new IllegalArgumentException(getClass().getSimpleName() + ": genome has " + genes.length
                    + " genes but the settings need " + geneCount());
        genesChanged();
    }

    @Override
    public String summary() {
        return getClass().getSimpleName() + ", " + genes.length + " genes";
    }

    /** The logistic function, the usual way to squeeze an activation into 0..1. */
    protected static double sigmoid(double x) {
        return 1.0 / (1.0 + Math.exp(-x));
    }

    @Override
    public String toString() {
        return summary() + " " + Arrays.toString(genes);
    }
}
