package frevo.problems;

import java.util.ArrayList;
import java.util.List;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("A two-wheeled robot with two light sensors has to find and reach a lamp somewhere around it. "
        + "A simple reactive robotics task: no memory needed, but the robot must learn to search and to steer.")
public class Light extends SingleProblem {

    @Param(value = "Lamp positions tried per evaluation; the fitness is the average.", min = 1)
    public int episodes = 20;

    @Param(value = "Longest duration of one episode in steps of 0.1 s.", min = 1)
    public int steps = 300;

    private static final double FIELD = 200, ROBOT_DIAMETER = 10, WHEEL_DIAMETER = 5, MOTOR_SPEED = 12;
    private static final double SENSOR_RANGE = 70, SENSOR_ANGLE = Math.toRadians(45), STEP_SECONDS = 0.1;

    private double x, y, heading; // heading 0 = up, clockwise, in radians
    private double lampX, lampY;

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
        return 2;
    }

    @Override
    public String[] inputNames() {
        return new String[] { "left light sensor", "right light sensor" };
    }

    @Override
    public String[] outputNames() {
        return new String[] { "left wheel", "right wheel" };
    }

    @Override
    public double evaluate(Controller controller, Trial trial) {
        double total = 0;
        int reached = 0;
        for (int episode = 0; episode < episodes; episode++) {
            x = y = 0;
            heading = trial.random.nextDouble() * 2 * Math.PI;
            double direction = trial.random.nextDouble() * 2 * Math.PI;
            double distance = 80 + trial.random.nextInt(25);
            lampX = distance * Math.cos(direction);
            lampY = distance * Math.sin(direction);
            controller.reset();
            List<double[]> trail = new ArrayList<>();

            int step = 0;
            boolean found = false;
            for (; step < steps && !found; step++) {
                double[] wheels = controller.step(new double[] { sensor(-1), sensor(+1) });
                drive(wheels[0], wheels[1]);
                found = Math.hypot(lampX - x, lampY - y) <= ROBOT_DIAMETER / 2 + 1;
                if (trial.recording()) {
                    trail.add(new double[] { x, y });
                    draw(trial, trail, episode, step);
                }
            }
            // Reaching the lamp counts most, being quick and ending up close count as well.
            double time = Math.exp((steps - step) / (double) steps) / Math.E;
            double gap = Math.hypot(lampX - x, lampY - y);
            double closeness = gap > SENSOR_RANGE ? 0 : Math.exp((SENSOR_RANGE - gap) / SENSOR_RANGE) / Math.E;
            total += (found ? 0.3 : 0) + 0.4 * time + 0.3 * closeness;
            if (found)
                reached++;
        }
        trial.note("lamps reached", reached);
        trial.framesPerSecond(30);
        return total / episodes;
    }

    /**
     * A light sensor sits on the left (-1) or right (+1) edge of the robot and
     * looks forward. It reports how close the lamp is, 0 if it does not see it.
     */
    private double sensor(int side) {
        double sx = x + Math.sin(heading + side * Math.PI / 2) * ROBOT_DIAMETER / 2;
        double sy = y - Math.cos(heading + side * Math.PI / 2) * ROBOT_DIAMETER / 2;
        double distance = Math.hypot(lampX - sx, lampY - sy);
        double bearing = Math.atan2(lampX - sx, -(lampY - sy)) - heading;
        bearing = Math.atan2(Math.sin(bearing), Math.cos(bearing)); // into -pi..pi
        return Math.abs(bearing) < SENSOR_ANGLE / 2 && distance <= SENSOR_RANGE ? 1 - distance / SENSOR_RANGE : 0;
    }

    /** Differential drive: wheel commands 0..1 mean full speed backwards .. forwards. */
    private void drive(double left, double right) {
        double leftSpeed = (2 * left - 1) * MOTOR_SPEED, rightSpeed = (2 * right - 1) * MOTOR_SPEED;
        heading += WHEEL_DIAMETER / ROBOT_DIAMETER * (leftSpeed - rightSpeed) * STEP_SECONDS;
        double forward = WHEEL_DIAMETER / 4 * (leftSpeed + rightSpeed) * STEP_SECONDS;
        double nx = x + forward * Math.sin(heading), ny = y - forward * Math.cos(heading);
        double limit = FIELD / 2 - ROBOT_DIAMETER / 2;
        if (Math.abs(nx) <= limit && Math.abs(ny) <= limit) { // the walls stop the robot
            x = nx;
            y = ny;
        }
    }

    private void draw(Trial trial, List<double[]> trail, int episode, int step) {
        double half = FIELD / 2;
        Scene s = trial.frame(-half - 5, -half - 5, half + 5, half + 5);
        s.color("#1f2937").rect(-half, -half, FIELD, FIELD);
        s.color("#3b3f1a").circle(lampX, lampY, SENSOR_RANGE);
        s.color("#fde047").circle(lampX, lampY, 4);
        s.color("#60a5fa");
        for (int i = 1; i < trail.size(); i++)
            s.line(trail.get(i - 1)[0], trail.get(i - 1)[1], trail.get(i)[0], trail.get(i)[1], 0.6);
        s.color("#e5e7eb").circle(x, y, ROBOT_DIAMETER / 2);
        s.color("#ef4444").line(x, y, x + Math.sin(heading) * ROBOT_DIAMETER / 2, y - Math.cos(heading)
                * ROBOT_DIAMETER / 2, 1.2);
        s.caption("lamp " + (episode + 1) + " of " + episodes + "   step " + step);
    }
}
