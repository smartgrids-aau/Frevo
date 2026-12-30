package frevo.problems;

import java.util.ArrayList;
import java.util.List;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("Fireflies learn to flash in unison. Every firefly has an inner clock and flashes when it runs out; seeing "
        + "neighbours flash - a moment late - its controller may push the clock forward. No firefly sees the whole "
        + "swarm, yet the swarm should end up flashing together, once per period. A classic of self-organisation.")
public class Fireflies extends SingleProblem {

    @Param(value = "Number of fireflies, arranged in a ring.", min = 2)
    public int fireflies = 12;

    @Param(value = "Neighbours a firefly sees on each side.", min = 1)
    public int reach = 2;

    @Param(value = "Steps it takes until a flash is seen. Delays are what makes synchronising hard: "
            + "answering every flash at once sets off endless echoes.", min = 0, max = 10)
    public int delay = 2;

    @Param(value = "Length of a night in steps; a clock takes 50 steps to run out.", min = 100)
    public int steps = 1000;

    @Param(value = "Nights per evaluation, each starting with random clocks.", min = 1)
    public int nights = 3;

    private static final int PERIOD = 50;

    @Override
    public boolean noisy() {
        return true;
    }

    @Override
    public int inputs() {
        return 2;
    }

    @Override
    public int outputs() {
        return 1;
    }

    @Override
    public double maxFitness() {
        return 0.99;
    }

    @Override
    public String[] inputNames() {
        return new String[] { "own clock", "share of neighbours flashing" };
    }

    @Override
    public String[] outputNames() {
        return new String[] { "push the clock forward" };
    }

    @Override
    public double evaluate(Controller controller, Trial trial) {
        double total = 0;
        for (int night = 0; night < nights; night++) {
            double[] clock = new double[fireflies];
            boolean[][] flashed = new boolean[steps][fireflies];
            int[] sinceFlash = new int[fireflies];
            List<Controller> brains = new ArrayList<>();
            for (int i = 0; i < fireflies; i++) {
                clock[i] = trial.random.nextDouble();
                sinceFlash[i] = PERIOD;
                brains.add(controller.copy());
            }
            for (int step = 0; step < steps; step++) {
                boolean[] visible = step > delay ? flashed[step - 1 - delay] : new boolean[fireflies];
                for (int i = 0; i < fireflies; i++) {
                    int seen = 0;
                    for (int d = 1; d <= reach; d++) {
                        if (visible[Math.floorMod(i - d, fireflies)])
                            seen++;
                        if (visible[Math.floorMod(i + d, fireflies)])
                            seen++;
                    }
                    // The clock runs on its own; the controller can only hurry it, never stop it.
                    double push = brains.get(i).step(new double[] { clock[i], seen / (2.0 * reach) })[0];
                    clock[i] += 1.0 / PERIOD + (seen > 0 ? push * (1 - clock[i]) : 0);
                    if (clock[i] >= 1) {
                        flashed[step][i] = true;
                        clock[i] = 0;
                    }
                    sinceFlash[i] = flashed[step][i] ? 0 : sinceFlash[i] + 1;
                }
                if (trial.recording())
                    draw(trial, night, step, sinceFlash, unison(flashed, Math.max(0, step - 2 * PERIOD), step + 1));
            }
            total += unison(flashed, steps * 2 / 3, steps); // judge the last third of the night
        }
        trial.framesPerSecond(25);
        return total / nights;
    }

    /**
     * How much the swarm flashes as one between two steps: for every flash,
     * the share of the others that flashed within a moment of it, averaged -
     * and scaled down if the swarm flashes more often than once per period,
     * which is what echoes look like.
     */
    private double unison(boolean[][] flashed, int from, int to) {
        int window = delay + 1, flashes = 0;
        double company = 0;
        for (int t = from; t < to; t++)
            for (int i = 0; i < fireflies; i++) {
                if (!flashed[t][i])
                    continue;
                flashes++;
                int others = 0;
                for (int j = 0; j < fireflies; j++) {
                    if (j == i)
                        continue;
                    for (int u = Math.max(from, t - window); u <= Math.min(to - 1, t + window); u++)
                        if (flashed[u][j]) {
                            others++;
                            break;
                        }
                }
                company += others / (double) (fireflies - 1);
            }
        if (flashes == 0)
            return 0;
        double expected = fireflies * (to - from) / (double) PERIOD;
        return company / flashes * Math.min(1, expected / flashes);
    }

    private void draw(Trial trial, int night, int step, int[] sinceFlash, double unison) {
        Scene s = trial.frame(-1.4, -1.4, 1.4, 1.4);
        s.color("#0b1020").rect(-1.4, -1.4, 2.8, 2.8);
        for (int i = 0; i < fireflies; i++) {
            double angle = 2 * Math.PI * i / fireflies;
            int glow = Math.max(0, 255 - sinceFlash[i] * 40);
            s.color(String.format("#%02x%02x%02x", 60 + glow * 195 / 255, 60 + glow * 180 / 255, 40))
                    .circle(Math.cos(angle), Math.sin(angle), 0.06 + 0.07 * glow / 255);
        }
        s.caption(String.format("night %d   step %d   flashing as one: %.2f", night + 1, step, unison));
    }
}
