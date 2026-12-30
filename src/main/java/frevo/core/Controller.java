package frevo.core;

/**
 * What a problem sees of a candidate: something that turns sensor values into
 * actions. Problems never deal with genomes, only with controllers.
 */
public interface Controller {

    /**
     * Computes one decision.
     *
     * @param inputs sensor values, as many as the problem's {@link Problem#inputs()}
     * @return one value per output, each within 0..1
     */
    double[] step(double[] inputs);

    /** Forgets everything the controller remembers, so a new episode can start. */
    void reset();

    /**
     * A controller with the same behaviour and a memory of its own. Problems
     * with several agents give every agent its own copy.
     */
    Controller copy();
}
