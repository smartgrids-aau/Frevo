package frevo.problems;

import frevo.core.Controller;
import frevo.core.GameProblem;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.Trial;

@Info("Team Pong: two teams defend their goal line with several paddles. All paddles of a team run copies of the "
        + "same controller and must share the work without being told how. A game that can only be scored by "
        + "letting candidates play each other.")
public class Pong extends GameProblem {

    @Param(value = "Paddles per team.", min = 1, max = 5)
    public int paddles = 2;

    @Param(value = "Length of a match in steps.", min = 1)
    public int steps = 1500;

    @Param(value = "Height of a paddle; the field is 60 high.", min = 1, max = 60)
    public double paddleHeight = 9;

    @Param(value = "Fastest paddle movement per step.", min = 0)
    public double paddleSpeed = 0.9;

    private static final double WIDTH = 100, HEIGHT = 60, BALL_SPEED = 1.1, MAX_BALL_SPEED = 2.2;

    private double[][] paddleY; // [team][paddle], centre of the paddle
    private double ballX, ballY, ballVx, ballVy;
    private final int[] goals = new int[2], returns = new int[2];

    @Override
    public int inputs() {
        return 5;
    }

    @Override
    public int outputs() {
        return 1;
    }

    @Override
    public String[] inputNames() {
        return new String[] { "own position", "offset to nearest team mate", "vertical offset to ball",
                "distance of ball from own goal line", "ball is approaching" };
    }

    @Override
    public String[] outputNames() {
        return new String[] { "move (0 = up, 1 = down)" };
    }

    @Override
    public double[] play(Controller[] teams, Trial trial) {
        Controller[][] brains = new Controller[2][paddles];
        paddleY = new double[2][paddles];
        for (int t = 0; t < 2; t++)
            for (int p = 0; p < paddles; p++) {
                brains[t][p] = teams[t].copy();
                paddleY[t][p] = HEIGHT * (p + 1) / (paddles + 1);
            }
        goals[0] = goals[1] = returns[0] = returns[1] = 0;
        serve(trial, trial.random.nextBoolean() ? 1 : -1);

        for (int step = 0; step < steps; step++) {
            for (int t = 0; t < 2; t++)
                for (int p = 0; p < paddles; p++) {
                    double command = brains[t][p].step(sense(t, p))[0];
                    paddleY[t][p] = clamp(paddleY[t][p] + (2 * command - 1) * paddleSpeed, paddleHeight / 2,
                            HEIGHT - paddleHeight / 2);
                }
            moveBall(trial);
            if (trial.recording())
                draw(trial, step);
        }
        trial.note("goals blue", goals[0]);
        trial.note("goals red", goals[1]);
        trial.framesPerSecond(60);
        // Goals decide; returned balls count a little, so that beginners have something to improve on.
        return new double[] { goals[0] - goals[1] + 0.05 * returns[0], goals[1] - goals[0] + 0.05 * returns[1] };
    }

    /** The world as seen from a paddle. Team 1 sees it mirrored, so one controller can play on either side. */
    private double[] sense(int team, int paddle) {
        double y = paddleY[team][paddle];
        double mate = 0, closest = Double.MAX_VALUE;
        for (int p = 0; p < paddles; p++)
            if (p != paddle && Math.abs(paddleY[team][p] - y) < closest) {
                closest = Math.abs(paddleY[team][p] - y);
                mate = (paddleY[team][p] - y) / HEIGHT;
            }
        double distance = team == 0 ? ballX : WIDTH - ballX;
        boolean approaching = team == 0 ? ballVx < 0 : ballVx > 0;
        return new double[] { y / HEIGHT, mate, (ballY - y) / HEIGHT, distance / WIDTH, approaching ? 1 : 0 };
    }

    private void serve(Trial trial, int direction) {
        ballX = WIDTH / 2;
        ballY = HEIGHT * (0.2 + 0.6 * trial.random.nextDouble());
        double angle = (trial.random.nextDouble() - 0.5) * Math.PI / 2;
        ballVx = direction * BALL_SPEED * Math.cos(angle);
        ballVy = BALL_SPEED * Math.sin(angle);
    }

    private void moveBall(Trial trial) {
        ballX += ballVx;
        ballY += ballVy;
        if (ballY < 0 || ballY > HEIGHT) { // bounce off the side walls
            ballY = ballY < 0 ? -ballY : 2 * HEIGHT - ballY;
            ballVy = -ballVy;
        }
        int defender = ballX < 0 ? 0 : ballX > WIDTH ? 1 : -1;
        if (defender < 0)
            return;
        for (int p = 0; p < paddles; p++) {
            double offset = (ballY - paddleY[defender][p]) / (paddleHeight / 2);
            if (Math.abs(offset) > 1)
                continue;
            // Returned: the ball leaves faster, at an angle set by where it hit the paddle.
            double speed = Math.min(MAX_BALL_SPEED, Math.hypot(ballVx, ballVy) * 1.04);
            double angle = offset * Math.PI / 3;
            ballVx = (defender == 0 ? 1 : -1) * speed * Math.cos(angle);
            ballVy = speed * Math.sin(angle);
            ballX = defender == 0 ? -ballX : 2 * WIDTH - ballX;
            returns[defender]++;
            return;
        }
        goals[1 - defender]++;
        serve(trial, defender == 0 ? -1 : 1); // the team that conceded receives the next ball
    }

    private static double clamp(double v, double low, double high) {
        return Math.max(low, Math.min(high, v));
    }

    private void draw(Trial trial, int step) {
        Scene s = trial.frame(-6, -4, WIDTH + 6, HEIGHT + 4);
        s.color("#111827").rect(-3, 0, WIDTH + 6, HEIGHT);
        s.color("#374151").line(WIDTH / 2, 0, WIDTH / 2, HEIGHT, 0.3);
        for (int t = 0; t < 2; t++) {
            s.color(t == 0 ? "#60a5fa" : "#f87171");
            for (int p = 0; p < paddles; p++)
                s.rect(t == 0 ? -2 : WIDTH + 0.5, paddleY[t][p] - paddleHeight / 2, 1.5, paddleHeight);
        }
        s.color("#f9fafb").circle(ballX, ballY, 1.1);
        s.caption("step " + (step + 1) + "   blue " + goals[0] + " : " + goals[1] + " red");
    }
}
