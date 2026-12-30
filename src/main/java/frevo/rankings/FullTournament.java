package frevo.rankings;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import frevo.core.Controller;
import frevo.core.Evolution;
import frevo.core.GameProblem;
import frevo.core.Info;
import frevo.core.Problem;
import frevo.core.Ranking;
import frevo.core.Representation;

@Info("Round robin: everybody plays everybody once on each side. The most reliable ranking for two-player games, "
        + "but the number of games grows with the square of the population.")
public class FullTournament extends Ranking {

    @Override
    public void rank(List<Representation> candidates, Evolution evolution) {
        int n = candidates.size();
        List<int[]> pairings = new ArrayList<>();
        for (int a = 0; a < n; a++)
            for (int b = 0; b < n; b++)
                if (a != b)
                    pairings.add(new int[] { a, b });
        double[] points = Games.play(candidates, pairings, evolution);
        for (int i = 0; i < n; i++)
            candidates.get(i).setFitness(points[i] / (2 * (n - 1)));
    }

    @Override
    public String unsupported(Problem problem) {
        return Games.unsupported(problem, 2);
    }
}

/** What the tournaments share: running a list of games in parallel and adding up the scores. */
final class Games {

    private Games() {
    }

    /**
     * Plays the given games.
     *
     * @param pairings one entry per game: the indices of the candidates that take part
     * @return the summed scores per candidate
     */
    static double[] play(List<Representation> candidates, List<int[]> pairings, Evolution evolution) {
        List<Callable<double[]>> games = new ArrayList<>();
        for (int g = 0; g < pairings.size(); g++) {
            int[] pairing = pairings.get(g);
            long salt = g;
            games.add(() -> {
                Controller[] players = new Controller[pairing.length];
                for (int i = 0; i < players.length; i++)
                    players[i] = candidates.get(pairing[i]).copy();
                return ((GameProblem) evolution.newProblem()).play(players, evolution.trial(salt));
            });
        }
        List<double[]> scores = evolution.parallel(games);
        double[] points = new double[candidates.size()];
        for (int g = 0; g < pairings.size(); g++)
            for (int i = 0; i < pairings.get(g).length; i++)
                points[pairings.get(g)[i]] += scores.get(g)[i];
        evolution.countEvaluations(pairings.size());
        return points;
    }

    static String unsupported(Problem problem, int playersSupported) {
        if (!(problem instanceof GameProblem game))
            return problem.getClass().getSimpleName() + " scores candidates one by one; use the Absolute ranking";
        if (game.roles() != null)
            return problem.getClass().getSimpleName() + " has different roles; use a co-evolution method";
        if (playersSupported > 0 && game.players() != playersSupported)
            return "a tournament pairs two players, but " + problem.getClass().getSimpleName() + " has " + game.players();
        return null;
    }
}
