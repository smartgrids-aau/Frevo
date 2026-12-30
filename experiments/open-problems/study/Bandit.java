package study;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("A two-armed bandit whose rule changes without notice: one arm pays more often, and at some point in every "
        + "episode the two arms swap roles. The controller only learns from what it won; to do well it has to notice "
        + "the change and adapt within the episode. A task for controllers that learn while they act.")
public class Bandit extends SingleProblem {

    @Param(value = "Pulls per episode.", min = 10)
    public int pulls = 100;

    @Param(value = "Episodes per evaluation; the fitness is the average.", min = 1)
    public int episodes = 20;

    @Param(value = "How often the good arm pays out.", min = 0.5, max = 1)
    public double good = 0.85;

    @Param(value = "How often the poor arm pays out.", min = 0, max = 0.5)
    public double poor = 0.15;

    @Param(value = "Times the arms swap roles during an episode, at random moments.", min = 0, max = 5)
    public int reversals = 2;

    @Override
    public int inputs() {
        return 3;
    }

    @Override
    public int outputs() {
        return 1;
    }

    @Override
    public String[] inputNames() {
        return new String[] { "won last time", "pulled arm A last time", "pulled arm B last time" };
    }

    @Override
    public String[] outputNames() {
        return new String[] { "arm (below 0.5: A, above: B)" };
    }

    @Override
    public double evaluate(Controller controller, Trial trial) {
        double total = 0;
        for (int episode = 0; episode < episodes; episode++) {
            // The moments at which the rule changes.
            boolean[] swap = new boolean[pulls];
            for (int r = 0; r < reversals; r++)
                swap[(int) (pulls * (0.15 + 0.7 * (r + trial.random.nextDouble()) / reversals))] = true;
            int goodArm = trial.random.nextInt(2);
            controller.reset();
            double[] in = { 0, 0, 0 };
            double won = 0;
            for (int pull = 0; pull < pulls; pull++) {
                if (swap[pull])
                    goodArm = 1 - goodArm;
                int arm = controller.step(in)[0] > 0.5 ? 1 : 0;
                boolean win = trial.random.nextDouble() < (arm == goodArm ? good : poor);
                won += win ? 1 : 0;
                in = new double[] { win ? 1 : 0, arm == 0 ? 1 : 0, arm == 1 ? 1 : 0 };
                if (trial.recording()) {
                    Scene s = trial.frame(0, 0, 10, 4);
                    s.color("#374151").rect(0, 0, 10, 4);
                    s.color(goodArm == 0 ? "#16a34a" : "#6b7280").rect(1, 1, 3, 2);
                    s.color(goodArm == 1 ? "#16a34a" : "#6b7280").rect(6, 1, 3, 2);
                    s.color(win ? "#fde047" : "#ef4444").circle(arm == 0 ? 2.5 : 7.5, 3.4, 0.4);
                    s.caption("episode " + (episode + 1) + "   pull " + (pull + 1) + "   won " + (int) won);
                }
            }
            // 1 = what a controller that always knew the good arm would win on average
            total += won / (pulls * good);
        }
        trial.framesPerSecond(12);
        return total / episodes;
    }
}
