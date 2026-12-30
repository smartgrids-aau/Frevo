package study;

import java.util.ArrayList;
import java.util.List;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("A deceptive maze: a robot with range finders and a compass has to reach a goal inside a walled room whose only "
        + "door is on the far side. Getting closer as the crow flies leads to the wall and no further; the way in leads "
        + "around the room, away from the goal, first. "
        + "Fitness that rewards closeness is a trap here, which is what novelty-driven search is made for "
        + "(after Lehman and Stanley's 'hard maze').")
public class HardMaze extends SingleProblem {

    @Param(value = "Longest duration of the run in steps.", min = 1)
    public int steps = 600;

    @Param("Tell the robot where the goal is (two compass inputs). Without, it has to find the way blindly and is "
            + "guided by the fitness alone.")
    public boolean compass = false;

    @Param(value = "Width of the door of the room; narrower is harder.", min = 10, max = 100)
    public double gap = 20;

    private static final double SIZE = 200, RADIUS = 3, SPEED = 3.5, TURN = Math.toRadians(25), RANGE = 50, GOAL_RADIUS = 8;
    private static final double[] RAY_ANGLES = { -Math.PI / 2, -Math.PI / 4, 0, Math.PI / 4, Math.PI / 2 };

    private final List<double[]> segments = new ArrayList<>();
    private double x, y, heading; // heading 0 = up (towards smaller y), clockwise
    private final double goalX = 100, goalY = 122;

    @Override
    public int inputs() {
        return RAY_ANGLES.length + 2;
    }

    @Override
    public int outputs() {
        return 2;
    }

    @Override
    public double maxFitness() {
        return 1.0;
    }

    @Override
    public String[] inputNames() {
        return new String[] { "range left", "range front-left", "range front", "range front-right", "range right",
                "goal: right of heading", "goal: ahead of heading" };
    }

    @Override
    public String[] outputNames() {
        return new String[] { "turn (0 = left, 1 = right)", "speed" };
    }

    private void build() {
        segments.clear();
        segments.add(new double[] { 0, 0, SIZE, 0 });
        segments.add(new double[] { SIZE, 0, SIZE, SIZE });
        segments.add(new double[] { SIZE, SIZE, 0, SIZE });
        segments.add(new double[] { 0, SIZE, 0, 0 });
        // A walled room in the middle with the goal inside, close to the wall that faces the start. The only door
        // is in the opposite wall, so the way leads around the room, away from the goal.
        double left = 60, right = 140, top = 30, bottom = 135, door = gap / 2;
        segments.add(new double[] { left, bottom, right, bottom });
        segments.add(new double[] { left, top, left, bottom });
        segments.add(new double[] { right, top, right, bottom });
        segments.add(new double[] { left, top, 100 - door, top });
        segments.add(new double[] { 100 + door, top, right, top });
    }

    @Override
    public double evaluate(Controller controller, Trial trial) {
        build();
        x = 100;
        y = 185;
        heading = 0;
        controller.reset();
        List<double[]> trail = new ArrayList<>();
        boolean reached = false;
        int step = 0;
        for (; step < steps && !reached; step++) {
            double[] in = new double[inputs()];
            for (int r = 0; r < RAY_ANGLES.length; r++)
                in[r] = 1 - Math.min(RANGE, distanceToWall(heading + RAY_ANGLES[r])) / RANGE;
            double bearing = Math.atan2(goalX - x, -(goalY - y)) - heading; // towards the goal, relative to the heading
            in[RAY_ANGLES.length] = compass ? Math.sin(bearing) : 0;
            in[RAY_ANGLES.length + 1] = compass ? Math.cos(bearing) : 0;
            double[] out = controller.step(in);
            heading += (2 * out[0] - 1) * TURN;
            move(out[1] * SPEED);
            reached = Math.hypot(goalX - x, goalY - y) <= GOAL_RADIUS;
            if (trial.recording()) {
                trail.add(new double[] { x, y });
                draw(trial, trail, step);
            }
        }
        trial.behavior(x / SIZE, y / SIZE); // where it ended up: what novelty search compares
        double distance = Math.hypot(goalX - x, goalY - y);
        trial.note("final distance to the goal", distance);
        trial.framesPerSecond(40);
        // Reaching the goal scores 1; otherwise the closer as the crow flies, the better - and that is the trap.
        return reached ? 1.0 : 0.9 * (1 - distance / Math.hypot(SIZE, SIZE));
    }

    /** Moves forward unless a wall is in the way; the robot stops at a wall and has to turn. */
    private void move(double distance) {
        double nx = x + distance * Math.sin(heading), ny = y - distance * Math.cos(heading);
        if (free(nx, ny)) {
            x = nx;
            y = ny;
        }
    }

    private boolean free(double px, double py) {
        for (double[] s : segments)
            if (distanceToSegment(px, py, s) < RADIUS)
                return false;
        return true;
    }

    private static double distanceToSegment(double px, double py, double[] s) {
        double dx = s[2] - s[0], dy = s[3] - s[1];
        double t = Math.max(0, Math.min(1, ((px - s[0]) * dx + (py - s[1]) * dy) / (dx * dx + dy * dy)));
        return Math.hypot(px - (s[0] + t * dx), py - (s[1] + t * dy));
    }

    /** Distance along a ray from the robot to the nearest wall; at least RANGE if there is none within it. */
    private double distanceToWall(double angle) {
        double dx = Math.sin(angle), dy = -Math.cos(angle), nearest = RANGE;
        for (double[] s : segments) {
            double ex = s[2] - s[0], ey = s[3] - s[1];
            double denominator = dx * ey - dy * ex;
            if (Math.abs(denominator) < 1e-12)
                continue;
            double t = ((s[0] - x) * ey - (s[1] - y) * ex) / denominator; // along the ray
            double u = ((s[0] - x) * dy - (s[1] - y) * dx) / denominator; // along the wall
            if (t >= 0 && u >= 0 && u <= 1)
                nearest = Math.min(nearest, t);
        }
        return nearest;
    }

    private void draw(Trial trial, List<double[]> trail, int step) {
        Scene s = trial.frame(-5, -5, SIZE + 5, SIZE + 5);
        s.color("#111827").rect(0, 0, SIZE, SIZE);
        s.color("#374151").circle(goalX, goalY, GOAL_RADIUS);
        s.color("#fde047").circle(goalX, goalY, 3);
        s.color("#9ca3af");
        for (double[] w : segments)
            s.line(w[0], w[1], w[2], w[3], 2);
        s.color("#60a5fa");
        for (int i = 1; i < trail.size(); i++)
            s.line(trail.get(i - 1)[0], trail.get(i - 1)[1], trail.get(i)[0], trail.get(i)[1], 0.8);
        s.color("#e5e7eb").circle(x, y, RADIUS);
        s.color("#ef4444").line(x, y, x + Math.sin(heading) * 6, y - Math.cos(heading) * 6, 1);
        s.caption("step " + step + "   distance to the goal " + Math.round(Math.hypot(goalX - x, goalY - y)));
    }
}
