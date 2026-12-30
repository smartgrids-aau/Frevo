package frevo.core;

/**
 * A problem that scores one candidate at a time. If the simulation has
 * several agents, they all use copies of the same controller
 * ({@link Controller#copy()}).
 */
public abstract class SingleProblem extends Problem {

    /**
     * Runs the simulation with the given controller.
     *
     * @param controller a fresh controller that belongs to this call alone
     * @param trial      the source of randomness and the canvas for replays
     * @return the fitness; higher is better
     */
    public abstract double evaluate(Controller controller, Trial trial);
}
