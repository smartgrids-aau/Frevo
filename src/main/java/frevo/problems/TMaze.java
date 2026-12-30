package frevo.problems;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("A memory test: remember a signal until the end of a corridor. The signal at the start shows whether the reward is left or right; at the "
        + "junction at its end, many steps later, the agent has to turn the right way. "
        + "Impossible without memory: a feed-forward network cannot beat chance.")
public class TMaze extends SingleProblem {

    @Param(value = "Shortest corridor, in steps between signal and junction.", min = 1)
    public int minLength = 5;

    @Param(value = "Longest corridor. Each run through the maze draws a length between the two.", min = 1)
    public int maxLength = 15;

    @Param(value = "Runs through the maze per evaluation; half of them with the reward on either side.", min = 2)
    public int episodes = 20;

    @Param(value = "Strength of random flicker on the signal sensors while walking, 0 for none.", min = 0, max = 1)
    public double noise = 0.1;

    @Override
    public boolean noisy() {
        return true;
    }

    @Override
    public int inputs() {
        return 3;
    }

    @Override
    public int outputs() {
        return 1;
    }

    @Override
    public double maxFitness() {
        return 1.0;
    }

    @Override
    public String[] inputNames() {
        return new String[] { "signal left", "signal right", "at the junction" };
    }

    @Override
    public String[] outputNames() {
        return new String[] { "turn (0 = left, 1 = right)" };
    }

    @Override
    public double evaluate(Controller controller, Trial trial) {
        double score = 0;
        for (int episode = 0; episode < episodes; episode++) {
            boolean right = episode % 2 == 0; // balanced, so guessing one side scores exactly one half
            int length = minLength + trial.random.nextInt(Math.max(1, maxLength - minLength + 1));
            controller.reset();
            controller.step(new double[] { right ? 0 : 1, right ? 1 : 0, 0 });
            draw(trial, episode, right, length, 0, -1);
            for (int step = 1; step <= length; step++) {
                controller.step(new double[] { noise * trial.random.nextDouble(), noise * trial.random.nextDouble(), 0 });
                draw(trial, episode, right, length, step, -1);
            }
            double turn = controller.step(new double[] { 0, 0, 1 })[0];
            // Graded around the middle so that evolution can feel its way, but a clear turn is enough:
            // 0.625 towards the reward or more scores 1, undecided (0.5) scores a half, clearly wrong scores 0.
            double correctness = right ? turn : 1 - turn;
            score += Math.max(0, Math.min(1, 0.5 + 4 * (correctness - 0.5)));
            draw(trial, episode, right, length, length + 1, turn > 0.5 ? 1 : 0);
        }
        trial.framesPerSecond(8);
        return score / episodes;
    }

    private void draw(Trial trial, int episode, boolean right, int length, int position, int turned) {
        if (!trial.recording())
            return;
        double end = length + 1;
        Scene s = trial.frame(-2, -4, maxLength + 4, 4);
        s.color("#e5e7eb").rect(-0.5, -0.5, end + 1, 1).rect(end - 0.5, -3, 1, 6);
        s.color(position == 0 ? "#f59e0b" : "#d1d5db").circle(0, right ? 1.2 : -1.2, 0.4); // the signal lamp
        s.color("#16a34a").circle(end, right ? 2.5 : -2.5, 0.35); // the reward
        double y = turned < 0 ? 0 : turned == 1 ? 2.5 : -2.5;
        s.color(turned < 0 ? "#2563eb" : (turned == 1) == right ? "#16a34a" : "#dc2626").circle(Math.min(position, end),
                y, 0.45);
        s.caption("run " + (episode + 1) + " of " + episodes + "   reward " + (right ? "right (below)" : "left (above)")
                + (turned < 0 ? "" : (turned == 1) == right ? "   correct" : "   wrong"));
    }
}
