package frevo.core;

/**
 * The task: a simulation that puts controllers to the test and scores them.
 * A problem defines the interface of the controllers (how many sensor values
 * they receive and how many actions they return) and knows nothing about how
 * controllers are built or optimised.
 *
 * <p>Extend {@link SingleProblem} when one candidate can be scored on its own,
 * or {@link GameProblem} when candidates can only be compared by letting them
 * meet.
 */
public abstract class Problem {

    /** Number of sensor values a controller receives per step. */
    public abstract int inputs();

    /** Number of action values a controller returns per step. */
    public abstract int outputs();

    /** The best fitness that can be reached, if known. Evolution stops there. */
    public double maxFitness() {
        return Double.POSITIVE_INFINITY;
    }

    /**
     * Whether the fitness of a candidate depends on the random conditions of the evaluation, so that a good score may
     * be luck. Survivors of a generation are then tested again in the next one instead of keeping the score they
     * were lucky with.
     */
    public boolean noisy() {
        return false;
    }

    /** Names of the sensor values, for documentation and for exported code. */
    public String[] inputNames() {
        return numbered("in", inputs());
    }

    /** Names of the action values, for documentation and for exported code. */
    public String[] outputNames() {
        return numbered("out", outputs());
    }

    private static String[] numbered(String prefix, int n) {
        String[] names = new String[n];
        for (int i = 0; i < n; i++)
            names[i] = prefix + i;
        return names;
    }
}
