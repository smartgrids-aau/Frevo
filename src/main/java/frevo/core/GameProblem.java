package frevo.core;

/**
 * A problem in which candidates meet: a match between players, or an ecosystem
 * with several species. A single match only tells how the participants did
 * against each other, so a ranking (tournament) or a co-evolution method
 * decides who plays whom.
 */
public abstract class GameProblem extends Problem {

    /** Number of controllers that take part in one game. */
    public int players() {
        return 2;
    }

    /**
     * Names of the sides if they differ (for example "prey" and "predator"),
     * one per player. A symmetric game, where every player has the same job,
     * returns null.
     */
    public String[] roles() {
        return null;
    }

    /**
     * Plays one game.
     *
     * @param players fresh controllers, one per player, in the order of {@link #roles()}
     * @param trial   the source of randomness and the canvas for replays
     * @return one score per player; higher is better
     */
    public abstract double[] play(Controller[] players, Trial trial);
}
