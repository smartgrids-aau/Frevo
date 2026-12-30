package frevo.core;

import java.util.List;

/**
 * Decides how a population is compared: assigns a fitness to every candidate.
 * For a {@link SingleProblem} that is one evaluation per candidate; for a
 * {@link GameProblem} it is a tournament.
 */
public abstract class Ranking {

    /**
     * Assigns a fitness to every candidate of the list. The order of the list
     * does not have to be changed; {@link Evolution#evaluate} sorts afterwards.
     */
    public abstract void rank(List<Representation> candidates, Evolution evolution);

    /** Says why this ranking cannot work with the given problem, or returns null if it can. */
    public abstract String unsupported(Problem problem);
}
