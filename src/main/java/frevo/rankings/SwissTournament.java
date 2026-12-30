package frevo.rankings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import frevo.core.Evolution;
import frevo.core.GameProblem;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Problem;
import frevo.core.Ranking;
import frevo.core.Representation;

@Info("Swiss system: in every round candidates with similar scores so far meet. A handful of rounds gives a usable "
        + "ranking with far fewer games than a round robin. Works for games with any number of players.")
public class SwissTournament extends Ranking {

    @Param(value = "Number of rounds; 0 chooses log2(population) + 1.", min = 0)
    public int rounds = 0;

    @Override
    public void rank(List<Representation> candidates, Evolution evolution) {
        int n = candidates.size();
        int players = ((GameProblem) evolution.problem()).players();
        int count = rounds > 0 ? rounds : (int) Math.ceil(Math.log(n) / Math.log(2)) + 1;
        double[] points = new double[n];
        int[] games = new int[n];

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++)
            order.add(i);
        Collections.shuffle(order, evolution.random());

        for (int round = 0; round < count; round++) {
            // The best so far first; the shuffle of the first round decides ties.
            if (round > 0)
                order.sort((a, b) -> Double.compare(points[b], points[a]));
            List<int[]> pairings = new ArrayList<>();
            for (int i = 0; i + players <= n; i += players) {
                int[] game = new int[players];
                for (int p = 0; p < players; p++)
                    game[p] = order.get(i + (p + round) % players); // sides alternate from round to round
                pairings.add(game);
            }
            double[] gained = Games.play(candidates, pairings, evolution);
            for (int[] game : pairings)
                for (int index : game) {
                    points[index] += gained[index];
                    games[index]++;
                }
            if (n % players != 0) // whoever sat out goes first next time
                Collections.rotate(order, n % players);
        }
        for (int i = 0; i < n; i++)
            candidates.get(i).setFitness(games[i] == 0 ? 0 : points[i] / games[i]);
    }

    @Override
    public String unsupported(Problem problem) {
        return Games.unsupported(problem, 0);
    }
}
