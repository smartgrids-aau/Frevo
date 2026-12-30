package frevo.problems;

import frevo.core.Controller;
import frevo.core.GameProblem;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.Trial;

@Info("Robot soccer between two teams of identical players. Each player is a copy of its team's controller and sees only "
        + "what is nearest: ball, team mate, opponent, the goals. Nobody is assigned a position; team play has to "
        + "organise itself. The case study FREVO was built around.")
public class Soccer extends GameProblem {

    @Param(value = "Players per team.", min = 1, max = 11)
    public int players = 4;

    @Param(value = "Length of a match in steps.", min = 1)
    public int steps = 600;

    @Param(value = "Points for a goal. Everything else below only matters while goals are rare.", min = 0)
    public double goalReward = 10;

    @Param(value = "Points for keeping the ball in the opponent's half for the whole match.", min = 0)
    public double pressureReward = 2;

    @Param(value = "Points for touching the ball (counted up to ten kicks).", min = 0)
    public double kickReward = 0.05;

    @Param(value = "Points for staying near the ball for the whole match (average over the team).", min = 0)
    public double chaseReward = 0.5;

    private static final double LENGTH = 100, WIDTH = 60, GOAL = 16, PLAYER_SPEED = 0.8, KICK_RANGE = 2.0;
    private static final double KICK_SPEED = 3.0, FRICTION = 0.96;

    private double[][][] position; // [team][player][x, y]
    private double ballX, ballY, ballVx, ballVy;
    private final int[] goals = new int[2], kicks = new int[2];
    private final double[] pressure = new double[2], closeness = new double[2];

    @Override
    public int inputs() {
        return 12;
    }

    @Override
    public int outputs() {
        return 4;
    }

    @Override
    public String[] inputNames() {
        return new String[] { "ball ahead", "ball sideways", "team mate ahead", "team mate sideways", "opponent ahead",
                "opponent sideways", "opponent goal ahead", "opponent goal sideways", "own goal ahead",
                "own goal sideways", "left touchline", "right touchline" };
    }

    @Override
    public String[] outputNames() {
        return new String[] { "run ahead/back", "run sideways", "kick ahead/back", "kick sideways" };
    }

    @Override
    public double[] play(Controller[] teams, Trial trial) {
        Controller[][] brains = new Controller[2][players];
        position = new double[2][players][2];
        for (int t = 0; t < 2; t++)
            for (int p = 0; p < players; p++)
                brains[t][p] = teams[t].copy();
        goals[0] = goals[1] = kicks[0] = kicks[1] = 0;
        pressure[0] = pressure[1] = closeness[0] = closeness[1] = 0;
        kickOff(trial);

        for (int step = 0; step < steps; step++) {
            // All players decide on the same situation; the order of teams must not matter.
            double[][][] decisions = new double[2][players][];
            for (int t = 0; t < 2; t++)
                for (int p = 0; p < players; p++)
                    decisions[t][p] = brains[t][p].step(sense(t, p));
            int first = trial.random.nextInt(2);
            for (int i = 0; i < 2; i++) {
                int t = (first + i) % 2;
                for (int p = 0; p < players; p++)
                    act(t, p, decisions[t][p]);
            }
            moveBall(trial);
            for (int t = 0; t < 2; t++) {
                boolean inOpponentHalf = t == 0 ? ballX > LENGTH / 2 : ballX < LENGTH / 2;
                pressure[t] += inOpponentHalf ? 1.0 / steps : 0;
                double sum = 0;
                for (double[] p : position[t])
                    sum += Math.max(0, 1 - Math.hypot(p[0] - ballX, p[1] - ballY) / (LENGTH / 2));
                closeness[t] += sum / players / steps;
            }
            if (trial.recording())
                draw(trial, step);
        }
        trial.note("goals blue", goals[0]);
        trial.note("goals red", goals[1]);
        trial.framesPerSecond(30);
        double[] score = new double[2];
        for (int t = 0; t < 2; t++)
            score[t] = goalReward * (goals[t] - goals[1 - t]) + pressureReward * pressure[t] + kickReward
                    * Math.min(10, kicks[t]) + chaseReward * closeness[t];
        return score;
    }

    private void kickOff(Trial trial) {
        ballX = LENGTH / 2;
        ballY = WIDTH / 2 + (trial.random.nextDouble() - 0.5) * 10;
        ballVx = ballVy = 0;
        for (int t = 0; t < 2; t++)
            for (int p = 0; p < players; p++) {
                double depth = 10 + 30 * trial.random.nextDouble();
                position[t][p][0] = t == 0 ? LENGTH / 2 - depth : LENGTH / 2 + depth;
                position[t][p][1] = WIDTH * (p + 0.5 + 0.4 * (trial.random.nextDouble() - 0.5)) / players;
            }
    }

    /**
     * What a player sees, in its own frame: "ahead" points at the opponent's
     * goal, so the same controller can play in either direction.
     */
    private double[] sense(int team, int player) {
        double[] me = position[team][player];
        double dir = team == 0 ? 1 : -1;
        double[] in = new double[12];
        put(in, 0, ballX - me[0], ballY - me[1], dir);
        double[] mate = nearest(position[team], me, player), foe = nearest(position[1 - team], me, -1);
        if (mate != null)
            put(in, 2, mate[0] - me[0], mate[1] - me[1], dir);
        put(in, 4, foe[0] - me[0], foe[1] - me[1], dir);
        put(in, 6, (team == 0 ? LENGTH : 0) - me[0], WIDTH / 2 - me[1], dir);
        put(in, 8, (team == 0 ? 0 : LENGTH) - me[0], WIDTH / 2 - me[1], dir);
        in[10] = (dir > 0 ? me[1] : WIDTH - me[1]) / WIDTH;
        in[11] = (dir > 0 ? WIDTH - me[1] : me[1]) / WIDTH;
        return in;
    }

    private static void put(double[] in, int at, double dx, double dy, double dir) {
        in[at] = dir * dx / LENGTH;
        in[at + 1] = dir * dy / LENGTH;
    }

    private static double[] nearest(double[][] group, double[] me, int skip) {
        double[] best = null;
        for (int i = 0; i < group.length; i++)
            if (i != skip && (best == null || Math.hypot(group[i][0] - me[0], group[i][1] - me[1]) < Math.hypot(best[0]
                    - me[0], best[1] - me[1])))
                best = group[i];
        return best;
    }

    private void act(int team, int player, double[] out) {
        double dir = team == 0 ? 1 : -1;
        double[] me = position[team][player];
        double runX = 2 * out[0] - 1, runY = 2 * out[1] - 1;
        double pace = Math.max(1, Math.hypot(runX, runY));
        me[0] = Math.max(0, Math.min(LENGTH, me[0] + dir * runX / pace * PLAYER_SPEED));
        me[1] = Math.max(0, Math.min(WIDTH, me[1] + dir * runY / pace * PLAYER_SPEED));
        if (Math.hypot(ballX - me[0], ballY - me[1]) > KICK_RANGE)
            return;
        double kickX = 2 * out[2] - 1, kickY = 2 * out[3] - 1, power = Math.hypot(kickX, kickY);
        if (power < 0.2)
            return; // too gentle to count as a kick
        ballVx = dir * kickX / Math.max(1, power) * KICK_SPEED;
        ballVy = dir * kickY / Math.max(1, power) * KICK_SPEED;
        kicks[team]++;
    }

    private void moveBall(Trial trial) {
        ballX += ballVx;
        ballY += ballVy;
        ballVx *= FRICTION;
        ballVy *= FRICTION;
        if (ballY < 0 || ballY > WIDTH) {
            ballY = ballY < 0 ? -ballY : 2 * WIDTH - ballY;
            ballVy = -ballVy;
        }
        if (ballX >= 0 && ballX <= LENGTH)
            return;
        if (Math.abs(ballY - WIDTH / 2) <= GOAL / 2) {
            goals[ballX > LENGTH ? 0 : 1]++;
            kickOff(trial);
        } else { // off the end wall next to the goal
            ballX = ballX < 0 ? -ballX : 2 * LENGTH - ballX;
            ballVx = -ballVx;
        }
    }

    private void draw(Trial trial, int step) {
        Scene s = trial.frame(-6, -4, LENGTH + 6, WIDTH + 4);
        s.color("#15803d").rect(0, 0, LENGTH, WIDTH);
        s.color("#bbf7d0").line(LENGTH / 2, 0, LENGTH / 2, WIDTH, 0.3);
        s.color("#f8fafc").rect(-2, WIDTH / 2 - GOAL / 2, 2, GOAL).rect(LENGTH, WIDTH / 2 - GOAL / 2, 2, GOAL);
        for (int t = 0; t < 2; t++) {
            s.color(t == 0 ? "#1d4ed8" : "#dc2626");
            for (double[] p : position[t])
                s.circle(p[0], p[1], 1.4);
        }
        s.color("#fde047").circle(ballX, ballY, 0.9);
        s.caption("step " + (step + 1) + "   blue " + goals[0] + " : " + goals[1] + " red");
    }
}
