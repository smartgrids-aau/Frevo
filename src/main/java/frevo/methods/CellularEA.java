package frevo.methods;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import frevo.core.Adaptation;
import frevo.core.Evolution;
import frevo.core.Info;
import frevo.core.Method;
import frevo.core.Param;
import frevo.core.Representation;

@Info("Cellular evolutionary algorithm (FREVO's 'CEA2D'). Candidates live on a grid and compete only with their eight "
        + "neighbours, so good solutions spread slowly and the population stays diverse - "
        + "slower than the GA on easy problems, more reliable on hard ones.")
public class CellularEA extends Method {

    @Param(value = "Width of the grid; the population is width x height.", min = 3)
    public int width = 20;

    @Param(value = "Height of the grid.", min = 3)
    public int height = 5;

    @Param(value = "Chance that a beaten candidate is replaced by a mutated copy of the best neighbour.", min = 0, max = 1)
    public double mutants = 0.65;

    @Param(value = "Chance that a beaten candidate is crossed with the best neighbour instead. "
            + "In the remaining cases it is replaced by a random newcomer.", min = 0, max = 1)
    public double children = 0.30;

    @Param(value = "Multiplier on the mutation strength of the representation (1: as set there). The best size of a "
            + "mutation can differ between methods and depend on the population size.", min = 0, max = 4, fine = true)
    public double mutationScale = 5.0 / 3; // a strength of exactly 1.0 on the representation's 0.6

    @Param(value = "Multiplier on the mutation rate of the representation, the share of the genes that change "
            + "(1: as set there). The best value depends on the size of the network and the strength of the mutations: "
            + "with strong mutations on a recurrent or spiking network 0.3 was better, on a growing network it was not.", min = 0, max = 4, fine = true)
    public double rateScale = 1;

    @Param(value = "Adapts the mutation rate while the run goes on, as in the GA: the mutants of a generation are split in three "
            + "groups at the current rate and 1 +/- rateStep times it, the group with the largest mean gain over the "
            + "neighbours its members come from gives its rate to the next generation.", fine = true)
    public Adaptation rateAdaptation = Adaptation.MEAN;

    @Param(value = "Relative step of the rate adaptation.", min = 0.001, max = 0.5, fine = true)
    public double rateStep = 0.05;

    @Override
    public void run(Evolution evolution) {
        Random random = evolution.random();
        List<Representation> grid = evolution.create(width * height); // cell (x, y) is element y * width + x
        Adapter rate = new Adapter(rateAdaptation, rateScale, rateStep);
        while (true) {
            List<Representation> ranked = new ArrayList<>(grid);
            evolution.evaluate(ranked); // sorts a copy; the grid keeps its order
            rate.adapt(grid, evolution);
            if (!evolution.next(ranked))
                return;

            List<Representation> next = new ArrayList<>(grid.size());
            for (int cell = 0; cell < grid.size(); cell++) {
                Representation self = grid.get(cell);
                Representation best = bestNeighbour(grid, cell);
                if (self.fitness() >= best.fitness()) {
                    next.add(self); // the local champion stays
                    continue;
                }
                double dice = random.nextDouble();
                Representation replacement;
                if (dice < mutants) {
                    replacement = best.copy();
                    replacement.mutate(random, mutationScale, rate.rateFor(replacement, best));
                } else if (dice < mutants + children) {
                    replacement = self.copy();
                    replacement.crossover(best, random);
                } else {
                    replacement = evolution.create();
                }
                next.add(replacement);
            }
            grid = next;
        }
    }

    /** The fittest of the eight surrounding cells; the grid wraps around at its borders. */
    private Representation bestNeighbour(List<Representation> grid, int cell) {
        int x = cell % width, y = cell / width;
        Representation best = null;
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dy == 0)
                    continue;
                Representation n = grid.get(Math.floorMod(y + dy, height) * width + Math.floorMod(x + dx, width));
                if (best == null || n.fitness() > best.fitness())
                    best = n;
            }
        return best;
    }
}
