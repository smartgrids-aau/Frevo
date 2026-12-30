package frevo.methods;

import java.util.IdentityHashMap;
import java.util.Map;

import frevo.core.Adaptation;
import frevo.core.Evolution;
import frevo.core.Representation;

/**
 * The mutation rate of a method, adapting while a run goes on. The mutants of a generation are split in three groups
 * that try the current rate, 1 + step times it and 1 - step times it; the group whose members gained most over their
 * parents on average gives its rate to the next generation. Used by the GA and the cellular algorithm.
 */
final class Adapter {

    private static final double LOWEST = 0.01;

    private record Origin(int group, Representation parent) {
    }

    private final boolean on;
    private final double step, highest;
    private double rate;
    private final Map<Representation, Origin> origins = new IdentityHashMap<>();

    Adapter(Adaptation mode, double start, double step) {
        this.on = mode != Adaptation.OFF;
        this.rate = start;
        this.step = step;
        this.highest = Math.max(1, start);
    }

    /** The rate for the next mutant, a copy of the parent (before or after a crossover), which joins a group. */
    double rateFor(Representation mutant, Representation parent) {
        if (!on)
            return rate;
        int group = origins.size() % 3;
        origins.put(mutant, new Origin(group, parent));
        return rate * factor(group);
    }

    private double factor(int group) {
        return group == 0 ? 1 : group == 1 ? 1 + step : 1 - step;
    }

    /** Rates the groups after an evaluation and lets the best one's rate go on; a tie keeps the rate. */
    void adapt(Iterable<Representation> evaluated, Evolution evolution) {
        if (origins.isEmpty())
            return;
        double[] gain = new double[3];
        int[] members = new int[3];
        for (Representation r : evaluated) {
            Origin origin = origins.get(r);
            double g = origin == null ? Double.NaN : r.fitness() - origin.parent().fitness();
            if (!Double.isNaN(g)) {
                gain[origin.group()] += g;
                members[origin.group()]++;
            }
        }
        int winner = -1;
        for (int g = 0; g < 3; g++)
            if (members[g] > 0 && (winner < 0 || gain[g] / members[g] > gain[winner] / members[winner]))
                winner = g;
        if (winner >= 0)
            rate = Math.max(LOWEST, Math.min(highest, rate * factor(winner)));
        evolution.record("rate", rate);
        origins.clear();
    }
}
