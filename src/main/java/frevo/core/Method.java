package frevo.core;

/**
 * The optimiser: creates candidates, has them evaluated and breeds better
 * ones. A method works with any representation through
 * {@link Representation#mutate}, {@link Representation#crossover} and
 * {@link Representation#copy}; everything else it needs comes from the
 * {@link Evolution} it is given.
 *
 * <p>The typical shape of {@link #run}:
 *
 * <pre>
 * List&lt;Representation&gt; population = evolution.create(50);
 * do {
 *     evolution.evaluate(population);             // sorted, best first
 *     if (!evolution.next(population)) break;     // statistics, stop conditions
 *     population = breed(population);
 * } while (true);
 * </pre>
 */
public abstract class Method {

    @Param(value = "Number of generations to run.", min = 1)
    public int generations = 200;

    /** Runs the optimisation until {@link Evolution#next} returns false. */
    public abstract void run(Evolution evolution);

    /**
     * Says why this method cannot work with the given problem and
     * representation, or returns null if it can.
     */
    public String unsupported(Problem problem, Representation representation) {
        if (problem instanceof GameProblem game && game.roles() != null)
            return getClass().getSimpleName() + " evolves one population, but " + problem.getClass().getSimpleName()
                    + " has different roles; use a co-evolution method";
        return null;
    }
}
