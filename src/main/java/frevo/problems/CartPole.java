package frevo.problems;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("A cart on a track balances one or two poles by pushing left or right - the classic control benchmark. "
        + "BALANCE starts with the pole almost upright; SWING_UP starts with it hanging down. "
        + "Without velocity sensors the controller needs memory.")
public class CartPole extends SingleProblem {

    public enum Task {
        /** Keep the poles from falling; fitness is the share of the time they stayed up. */
        BALANCE,
        /** Swing a hanging pole up and keep it there; fitness is how upright it was on average. */
        SWING_UP
    }

    @Param("BALANCE: keep the poles up. SWING_UP: bring a hanging pole up (one pole only).")
    public Task task = Task.BALANCE;

    @Param(value = "Number of poles on the cart. Two poles of different length are much harder than one.", min = 1, max = 2)
    public int poles = 1;

    @Param("Whether the controller is told the velocities. Without them it has to work them out itself, which needs memory.")
    public boolean velocities = true;

    @Param(value = "Length of an episode in control steps of 0.02 s.", min = 1)
    public int steps = 1000;

    @Param(value = "Episodes per evaluation. The first one uses the standard start, further ones random starts.", min = 1)
    public int episodes = 1;

    @Param(value = "Strongest push in newtons.", min = 0)
    public double force = 10;

    // Physical constants of the standard benchmark (Wieland 1991, Gomez & Miikkulainen 1999).
    private static final double GRAVITY = 9.8, CART_MASS = 1.0, TRACK = 2.4, FAIL_ANGLE = Math.toRadians(36);
    private static final double[] HALF_LENGTH = { 0.5, 0.05 }, MASS = { 0.1, 0.01 };
    private static final double DT = 0.01; // two integration steps per control step

    private double x, v; // cart position and velocity
    private final double[] angle = new double[2], spin = new double[2]; // 0 = upright

    /**
     * BALANCE uses the customary sensors of the benchmark: cart position and
     * one angle per pole, each with its velocity if enabled. SWING_UP reports
     * the angle as sine and cosine because the pole goes all the way round.
     */
    @Override
    public int inputs() {
        int perPole = (task == Task.SWING_UP ? 2 : 1) + (velocities ? 1 : 0);
        return (velocities ? 2 : 1) + poles * perPole;
    }

    @Override
    public int outputs() {
        return 1;
    }

    @Override
    public double maxFitness() {
        return task == Task.BALANCE ? 1.0 : Double.POSITIVE_INFINITY;
    }

    @Override
    public String[] inputNames() {
        String[] names = new String[inputs()];
        int i = 0;
        names[i++] = "cart position";
        if (velocities)
            names[i++] = "cart velocity";
        for (int p = 0; p < poles; p++) {
            if (task == Task.SWING_UP) {
                names[i++] = "sin(angle)";
                names[i++] = "cos(angle)";
            } else {
                names[i++] = "angle " + (p + 1);
            }
            if (velocities)
                names[i++] = "angular velocity " + (p + 1);
        }
        return names;
    }

    @Override
    public String[] outputNames() {
        return new String[] { "push (0 = left, 1 = right)" };
    }

    /** The first episode always starts the same way, further ones start at random. */
    @Override
    public boolean noisy() {
        return episodes > 1;
    }

    @Override
    public double evaluate(Controller controller, Trial trial) {
        if (task == Task.SWING_UP && poles != 1)
            throw new IllegalArgumentException("CartPole: SWING_UP works with one pole only");
        double total = 0;
        for (int episode = 0; episode < episodes; episode++) {
            start(episode, trial);
            controller.reset();
            double score = 0;
            int step = 0;
            for (; step < steps && !failed(); step++) {
                double push = (2 * controller.step(sense())[0] - 1) * force;
                integrate(push);
                integrate(push);
                score += task == Task.BALANCE ? 1 : (1 + Math.cos(angle[0])) / 2;
                if (trial.recording())
                    draw(trial, step, push);
            }
            total += score / steps;
            trial.note("steps", step);
        }
        trial.framesPerSecond(50);
        return total / episodes;
    }

    private void start(int episode, Trial trial) {
        x = v = 0;
        angle[0] = angle[1] = spin[0] = spin[1] = 0;
        if (task == Task.SWING_UP) {
            angle[0] = Math.PI;
            if (episode > 0)
                angle[0] += (trial.random.nextDouble() - 0.5) * 0.4;
        } else if (episode == 0) {
            angle[0] = Math.toRadians(4.5); // the customary start: long pole slightly tilted
        } else {
            x = (trial.random.nextDouble() - 0.5) * TRACK;
            angle[0] = Math.toRadians((trial.random.nextDouble() - 0.5) * 12);
            v = (trial.random.nextDouble() - 0.5) * 0.5;
        }
    }

    private boolean failed() {
        if (Math.abs(x) > TRACK)
            return true;
        if (task == Task.SWING_UP)
            return false;
        for (int p = 0; p < poles; p++)
            if (Math.abs(angle[p]) > FAIL_ANGLE)
                return true;
        return false;
    }

    private double[] sense() {
        double[] s = new double[inputs()];
        int i = 0;
        s[i++] = x / TRACK;
        if (velocities)
            s[i++] = v / 2;
        for (int p = 0; p < poles; p++) {
            if (task == Task.SWING_UP) {
                s[i++] = Math.sin(angle[p]);
                s[i++] = Math.cos(angle[p]);
            } else {
                s[i++] = angle[p] / FAIL_ANGLE;
            }
            if (velocities)
                s[i++] = spin[p] / (task == Task.SWING_UP ? 8 : 2);
        }
        return s;
    }

    // ---------------------------------------------------------------- physics

    /** One Runge-Kutta step of the full non-linear dynamics. State: x, v, angle 1, spin 1, angle 2, spin 2. */
    private void integrate(double push) {
        double[] s = { x, v, angle[0], spin[0], angle[1], spin[1] };
        double[] k1 = derivative(s, push);
        double[] k2 = derivative(add(s, k1, DT / 2), push);
        double[] k3 = derivative(add(s, k2, DT / 2), push);
        double[] k4 = derivative(add(s, k3, DT), push);
        for (int i = 0; i < s.length; i++)
            s[i] += DT / 6 * (k1[i] + 2 * k2[i] + 2 * k3[i] + k4[i]);
        x = s[0];
        v = s[1];
        angle[0] = s[2];
        spin[0] = s[3];
        angle[1] = s[4];
        spin[1] = s[5];
    }

    private static double[] add(double[] s, double[] k, double h) {
        double[] r = new double[s.length];
        for (int i = 0; i < s.length; i++)
            r[i] = s[i] + h * k[i];
        return r;
    }

    private double[] derivative(double[] s, double push) {
        double effectiveForce = push, effectiveMass = CART_MASS;
        for (int p = 0; p < poles; p++) {
            double a = s[2 + 2 * p], w = s[3 + 2 * p], sin = Math.sin(a), cos = Math.cos(a);
            effectiveForce += MASS[p] * HALF_LENGTH[p] * w * w * sin - 0.75 * MASS[p] * cos * GRAVITY * sin;
            effectiveMass += MASS[p] * (1 - 0.75 * cos * cos);
        }
        double acceleration = effectiveForce / effectiveMass;
        double[] d = new double[6];
        d[0] = s[1];
        d[1] = acceleration;
        for (int p = 0; p < poles; p++) {
            double a = s[2 + 2 * p];
            d[2 + 2 * p] = s[3 + 2 * p];
            d[3 + 2 * p] = 0.75 / HALF_LENGTH[p] * (GRAVITY * Math.sin(a) - acceleration * Math.cos(a));
        }
        return d;
    }

    // ---------------------------------------------------------------- drawing

    private void draw(Trial trial, int step, double push) {
        Scene s = trial.frame(-3, -1.5, 3, 0.7);
        s.color("#9aa3ad").line(-TRACK - 0.25, 0.16, TRACK + 0.25, 0.16, 0.03);
        s.color("#c2410c").rect(-TRACK - 0.3, 0, 0.05, 0.16).rect(TRACK + 0.25, 0, 0.05, 0.16);
        s.color("#2563eb").rect(x - 0.25, 0, 0.5, 0.14);
        if (Math.abs(push) > 0.05 * force)
            s.color("#f59e0b").line(x, 0.07, x + 0.04 * push, 0.07, 0.04);
        for (int p = poles - 1; p >= 0; p--) {
            double length = 2 * HALF_LENGTH[p];
            s.color(p == 0 ? "#111827" : "#dc2626").line(x, 0, x + length * Math.sin(angle[p]),
                    -length * Math.cos(angle[p]), p == 0 ? 0.045 : 0.03);
        }
        s.caption(String.format("step %d   t = %.2f s   x = %+.2f m", step, step * 2 * DT, x));
    }
}
