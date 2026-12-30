package frevo.core;

import java.util.Random;

/**
 * An evolvable controller: the genome of a candidate together with the rules
 * to vary it. Subclasses decide what the genome is (weights of a neural
 * network, the states of an automaton, a graph, ...). Methods never touch a
 * genome directly; they only call {@link #mutate}, {@link #crossover} and
 * {@link #copy}.
 *
 * <p>Life cycle: FREVO creates the instance, sets its {@link Param} fields,
 * calls {@link #init} once and from then on only copies and varies it.
 */
public abstract class Representation implements Controller {

    @Param(value = "Size of a mutation: how far a changed gene moves, as a share of the genome's own scale "
            + "(for weights, of their range; 1 is a step as large as the range). One setting for every method. "
            + "0.6 was as good or better than 0.3 on all of six problems of a sweep; small mutations (0.1) are "
            + "clearly worse.", min = 0, max = 4)
    public double mutationStrength = 0.6;

    private int inputs, outputs;
    private double fitness = Double.NaN;
    private double rateScale = 1; // only while a mutation is carried out

    /** Creates a random genome for the given interface. Called once per original candidate. */
    public final void init(int inputs, int outputs, Random random) {
        this.inputs = inputs;
        this.outputs = outputs;
        randomize(random);
    }

    /** Number of values {@link #step} expects. */
    public final int inputs() {
        return inputs;
    }

    /** Number of values {@link #step} returns. */
    public final int outputs() {
        return outputs;
    }

    // --------------------------------------------------------------- fitness

    /** The fitness assigned by the last evaluation; NaN if the candidate changed since or was never evaluated. */
    public final double fitness() {
        return fitness;
    }

    public final void setFitness(double fitness) {
        this.fitness = fitness;
    }

    public final boolean isEvaluated() {
        return !Double.isNaN(fitness);
    }

    // ------------------------------------------------------------- variation

    /** Changes the genome a little, by the representation's own {@link #mutationStrength}. */
    public final void mutate(Random random) {
        mutate(random, 1);
    }

    /**
     * Changes the genome a little.
     *
     * @param scale a method's multiplier on {@link #mutationStrength}: a method that does better with larger or
     *              smaller mutations than the representation's default says so here. The product is limited to
     *              0..4; what it means exactly is up to the subclass.
     */
    public final void mutate(Random random, double scale) {
        mutate(random, scale, 1);
    }

    /**
     * Changes the genome a little, with a multiplier on the strength and one on the mutation rate (the share of
     * the genome that is changed; the representation's own setting is {@code mutationRate}). A method that adapts the
     * rate while it runs passes its current value here.
     */
    public final void mutate(Random random, double scale, double rateScale) {
        fitness = Double.NaN;
        this.rateScale = rateScale;
        try {
            vary(random, Math.max(0, Math.min(4, mutationStrength * scale)));
        } finally {
            this.rateScale = 1;
        }
    }

    /** For {@link #vary}: the representation's own mutation rate times the method's multiplier, at most 1. */
    protected final double rate(double base) {
        return Math.min(1, base * rateScale);
    }

    /**
     * Mixes the other genome into this one. This candidate is the first
     * parent and becomes the child; the other parent is not changed.
     */
    public final void crossover(Representation other, Random random) {
        if (other.getClass() != getClass())
            throw new IllegalArgumentException("Cannot recombine " + getClass().getSimpleName() + " with "
                    + other.getClass().getSimpleName());
        recombine(other, random); // may look at both fitness values to prefer the fitter parent
        fitness = Double.NaN;
    }

    /** A deep copy: same genome, same settings, same fitness, fresh memory. */
    @Override
    public Representation copy() {
        Representation copy = blank();
        copy.load(save());
        copy.fitness = fitness;
        return copy;
    }

    /** A new instance with the same settings and interface but no genome yet. */
    protected final Representation blank() {
        Representation r = (Representation) Components.newInstance(getClass());
        Components.copySettings(this, r);
        r.inputs = inputs;
        r.outputs = outputs;
        return r;
    }

    // ------------------------------------------------- for subclasses to fill

    /** Fills the genome with random values. {@link #inputs()} and {@link #outputs()} are known. */
    protected abstract void randomize(Random random);

    /** Implements {@link #mutate}. */
    protected abstract void vary(Random random, double strength);

    /**
     * Implements {@link #crossover}; the other genome has the same class and
     * must not be modified. Both parents still have their fitness here.
     */
    protected abstract void recombine(Representation other, Random random);

    /** How different two genomes are; 0 for identical ones. Used to measure diversity and to form species. */
    public abstract double distance(Representation other);

    /** The genome as JSON data (maps, lists, numbers, strings, arrays of numbers). */
    public abstract Object save();

    /** Restores the genome from {@link #save()} data. Settings and interface are already in place. */
    public abstract void load(Object genome);

    /**
     * Restores a saved genome into a fresh instance.
     *
     * @param inputs  interface the genome was evolved for
     * @param outputs interface the genome was evolved for
     */
    public final void restore(int inputs, int outputs, Object genome) {
        this.inputs = inputs;
        this.outputs = outputs;
        load(genome);
    }

    /**
     * What this controller computes, written down for the export as source
     * code (see {@link frevo.export.Model}). Optional: a representation
     * without a model works everywhere except in {@code frevo export}.
     */
    public frevo.export.Model model() {
        throw new UnsupportedOperationException(getClass().getSimpleName() + " cannot be exported as source code: "
                + "it does not describe itself as a model.");
    }

    /** Facts about this candidate for display, e.g. the number of neurons. */
    public String summary() {
        return getClass().getSimpleName();
    }
}
