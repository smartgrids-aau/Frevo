package frevo.problems;

import java.util.ArrayDeque;
import java.util.Random;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("A team of drones has to fly over as much of an unknown area as possible. No drone knows where it is, where the "
        + "others are or what has been visited; it only feels what is directly around it: obstacles, the border and, if "
        + "it has the sensors, other drones. All drones run the same controller. After Fehervari, Elmenreich and "
        + "Yanmaz, 'Evolving a team of self-organizing UAVs to address spatial coverage problems' (2012).")
public class Drones extends SingleProblem {

    /** How a drone notices the others. */
    public enum Team {
        /** Another drone feels like an obstacle ("non-cooperative" in the paper). */
        UNSEEN(0),
        /** Sensors for drones in the four neighbouring cells. */
        FOUR(4),
        /** In all eight surrounding cells. */
        EIGHT(8),
        /** In the 24 cells up to two steps away. */
        WIDE(24);

        final int sensors;

        Team(int sensors) {
            this.sensors = sensors;
        }
    }

    /**
     * Who flies: the evolved controller, or one of the simple algorithms to compare it with. Their rules follow Yanmaz,
     * Costanzo, Bettstetter and Elmenreich, 'A discrete stochastic process for coverage analysis of autonomous UAV
     * networks' (2010), adapted to cells that hold one drone at most.
     */
    public enum Pilot {
        EVOLVED,
        /** To any open neighbouring cell. */
        RANDOM_WALK,
        /** Straight on; when the way is blocked, to any open neighbouring cell. */
        RANDOM_DIRECTION,
        /** The same, but when a drone is in the way, not back to where this one came from. */
        COOPERATIVE
    }

    @Param(value = "Number of drones.", min = 1)
    public int drones = 5;

    @Param("What a drone feels of the others. UNSEEN: another drone is indistinguishable from an obstacle; "
            + "FOUR, EIGHT, WIDE: separate sensors for drones in 4, 8 or 24 cells around.")
    public Team team = Team.FOUR;

    @Param(value = "Width and height of the area in cells.", min = 5, max = 200)
    public int size = 40;

    @Param(value = "Share of the area covered with obstacles.", min = 0, max = 0.5)
    public double obstacles = 0.1;

    @Param(value = "Length of a flight; every drone moves by one cell per step.", min = 1)
    public int steps = 400;

    @Param(value = "Flights per evaluation, each over a new area with new starting points.", min = 1)
    public int flights = 5;

    @Param("Lets a simple algorithm fly instead of the evolved controller, to have something to compare with. "
            + "RANDOM_WALK, RANDOM_DIRECTION (straight on until blocked) or COOPERATIVE (drones that meet part ways).")
    public Pilot pilot = Pilot.EVOLVED;

    /** North, south, west, east; then the diagonals, then the ring two cells away. */
    private static final int[][] AROUND = new int[24][];
    static {
        int[][] near = { { 0, -1 }, { 0, 1 }, { -1, 0 }, { 1, 0 }, { -1, -1 }, { 1, -1 }, { -1, 1 }, { 1, 1 } };
        System.arraycopy(near, 0, AROUND, 0, 8);
        int n = 8;
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++)
                if (Math.max(Math.abs(dx), Math.abs(dy)) == 2)
                    AROUND[n++] = new int[] { dx, dy };
    }

    private boolean[][] blocked; // obstacles
    private int[][] droneAt; // number of the drone in a cell, or -1
    private int[][] visitor; // the first drone that visited a cell, or -1
    private int[] x, y, heading; // per drone; the heading is an index into the first four of AROUND
    private int free, visited;

    @Override
    public boolean noisy() {
        return true;
    }

    @Override
    public int inputs() {
        return 4 + team.sensors;
    }

    @Override
    public int outputs() {
        return 2;
    }

    @Override
    public String[] inputNames() {
        String[] side = { "north", "south", "west", "east" };
        String[] names = new String[inputs()];
        for (int i = 0; i < 4; i++)
            names[i] = "blocked " + side[i];
        for (int i = 0; i < team.sensors; i++)
            names[4 + i] = "drone " + (i < 4 ? side[i] : "at " + AROUND[i][0] + "," + AROUND[i][1]);
        return names;
    }

    @Override
    public String[] outputNames() {
        return new String[] { "move x (0 = west, 1 = east)", "move y (0 = north, 1 = south)" };
    }

    /** The share of the free cells that was visited; a team that visits all of them also gets the share of time left. */
    @Override
    public double evaluate(Controller controller, Trial trial) {
        double total = 0;
        for (int flight = 0; flight < flights; flight++) {
            start(trial.random);
            Controller[] brains = new Controller[drones];
            for (int d = 0; d < drones; d++) {
                brains[d] = controller.copy();
                brains[d].reset();
            }
            int step = 0;
            for (; step < steps && visited < free; step++) {
                if (trial.recording() && flight == 0 && step % 2 == 0)
                    draw(trial, step);
                for (int d = 0; d < drones; d++)
                    move(d, pilot == Pilot.EVOLVED ? decide(brains[d], d) : reference(d, trial.random));
            }
            if (trial.recording() && flight == 0)
                draw(trial, step);
            total += visited / (double) free + (visited == free ? 1 - step / (double) steps : 0);
        }
        trial.note("coverage", total / flights);
        trial.framesPerSecond(20);
        return total / flights;
    }

    // --------------------------------------------------------------- the area

    private void start(Random random) {
        blocked = new boolean[size][size];
        droneAt = new int[size][size];
        visitor = new int[size][size];
        for (int row = 0; row < size; row++) {
            java.util.Arrays.fill(droneAt[row], -1);
            java.util.Arrays.fill(visitor[row], -1);
        }
        free = size * size;
        int wanted = (int) Math.round(obstacles * size * size), longest = Math.max(1, size / 5);
        for (int tries = 0; size * size - free < wanted && tries < 200; tries++) {
            int w = 1 + random.nextInt(longest), h = 1 + random.nextInt(longest);
            int left = random.nextInt(size - w + 1), top = random.nextInt(size - h + 1);
            if (w * h <= wanted - (size * size - free))
                build(left, top, w, h);
        }
        if (drones > free)
            throw new IllegalArgumentException("Drones: " + drones + " drones do not fit into " + free + " free cells");
        x = new int[drones];
        y = new int[drones];
        heading = new int[drones];
        visited = 0;
        for (int d = 0; d < drones; d++) {
            do {
                x[d] = random.nextInt(size);
                y[d] = random.nextInt(size);
            } while (blocked[y[d]][x[d]] || droneAt[y[d]][x[d]] >= 0);
            heading[d] = random.nextInt(4);
            occupy(d);
        }
    }

    /** Puts up a rectangular obstacle, unless it would cut off a part of the area. */
    private void build(int left, int top, int w, int h) {
        boolean[][] before = new boolean[size][];
        for (int row = 0; row < size; row++)
            before[row] = blocked[row].clone();
        int remaining = free;
        for (int row = top; row < top + h; row++)
            for (int column = left; column < left + w; column++)
                if (!blocked[row][column]) {
                    blocked[row][column] = true;
                    remaining--;
                }
        if (reachable() == remaining)
            free = remaining;
        else
            blocked = before;
    }

    /** Number of cells that can be reached from the first free one. */
    private int reachable() {
        boolean[][] seen = new boolean[size][size];
        ArrayDeque<int[]> open = new ArrayDeque<>();
        for (int cell = 0; cell < size * size && open.isEmpty(); cell++)
            if (!blocked[cell / size][cell % size])
                open.add(new int[] { cell % size, cell / size });
        int count = open.size();
        if (count > 0)
            seen[open.peek()[1]][open.peek()[0]] = true;
        while (!open.isEmpty()) {
            int[] c = open.poll();
            for (int side = 0; side < 4; side++) {
                int nx = c[0] + AROUND[side][0], ny = c[1] + AROUND[side][1];
                if (!wall(nx, ny) && !seen[ny][nx]) {
                    seen[ny][nx] = true;
                    count++;
                    open.add(new int[] { nx, ny });
                }
            }
        }
        return count;
    }

    private boolean wall(int cx, int cy) {
        return cx < 0 || cy < 0 || cx >= size || cy >= size || blocked[cy][cx];
    }

    private int droneIn(int cx, int cy) {
        return cx < 0 || cy < 0 || cx >= size || cy >= size ? -1 : droneAt[cy][cx];
    }

    // ------------------------------------------------------------- the drones

    /** What the evolved controller wants: the direction (index into AROUND), or -1 to stay. */
    private int decide(Controller brain, int d) {
        double[] sensors = new double[inputs()];
        for (int side = 0; side < 4; side++) {
            int cx = x[d] + AROUND[side][0], cy = y[d] + AROUND[side][1];
            sensors[side] = wall(cx, cy) || team == Team.UNSEEN && droneIn(cx, cy) >= 0 ? 1 : 0;
        }
        for (int i = 0; i < team.sensors; i++)
            sensors[4 + i] = droneIn(x[d] + AROUND[i][0], y[d] + AROUND[i][1]) >= 0 ? 1 : 0;
        double[] action = brain.step(sensors);
        double dx = action[0] - 0.5, dy = action[1] - 0.5;
        if (dx == 0 && dy == 0)
            return -1;
        return Math.abs(dx) > Math.abs(dy) ? dx < 0 ? 2 : 3 : dy < 0 ? 0 : 1;
    }

    /** The simple algorithms. */
    private int reference(int d, Random random) {
        boolean straight = pilot != Pilot.RANDOM_WALK;
        if (straight && open(d, heading[d]))
            return heading[d];
        boolean met = straight && droneIn(x[d] + AROUND[heading[d]][0], y[d] + AROUND[heading[d]][1]) >= 0;
        int back = pilot == Pilot.COOPERATIVE && met ? heading[d] ^ 1 : -1; // opposite directions differ in the last bit
        int choice = -1, options = 0;
        for (int side = 0; side < 4; side++)
            if (side != back && open(d, side) && random.nextInt(++options) == 0)
                choice = side; // every open side with the same chance
        if (choice >= 0)
            heading[d] = choice;
        return choice;
    }

    private boolean open(int d, int side) {
        int cx = x[d] + AROUND[side][0], cy = y[d] + AROUND[side][1];
        return !wall(cx, cy) && droneIn(cx, cy) < 0;
    }

    private void move(int d, int direction) {
        if (direction < 0 || !open(d, direction))
            return;
        droneAt[y[d]][x[d]] = -1;
        x[d] += AROUND[direction][0];
        y[d] += AROUND[direction][1];
        occupy(d);
    }

    private void occupy(int d) {
        droneAt[y[d]][x[d]] = d;
        if (visitor[y[d]][x[d]] < 0) {
            visitor[y[d]][x[d]] = d;
            visited++;
        }
    }

    // ---------------------------------------------------------------- drawing

    private static final String[] COLOURS = { "#2a78d6", "#eb6834", "#1baf7a", "#eda100", "#e87ba4", "#008300", "#6250d6",
            "#e34948" };
    private static final String[] TRAILS = { "#c4dbf5", "#fad3c4", "#bfe9d9", "#fae4b3", "#f8dce6", "#b8dcb8", "#d3cdf4",
            "#f8cbca" };

    /** Every cell in the light colour of the drone that visited it first; cells in a row are drawn as one bar. */
    private void draw(Trial trial, int step) {
        Scene s = trial.frame(-0.5, -0.5, size + 0.5, size + 0.5);
        s.color("#ffffff").rect(0, 0, size, size);
        for (int row = 0; row < size; row++)
            for (int from = 0, to; from < size; from = to) {
                int colour = colour(from, row);
                for (to = from + 1; to < size && colour(to, row) == colour;)
                    to++;
                if (colour != -1)
                    s.color(colour == -2 ? "#55585e" : TRAILS[colour]).rect(from, row, to - from, row < size - 1 ? 1.05 : 1); // no seams
            }
        s.color("#55585e").line(0, 0, size, 0, 0.15).line(size, 0, size, size, 0.15).line(size, size, 0, size, 0.15)
                .line(0, size, 0, 0, 0.15);
        for (int d = 0; d < drones; d++)
            s.color(COLOURS[d % COLOURS.length]).circle(x[d] + 0.5, y[d] + 0.5, Math.max(0.5, size / 70.0));
        s.caption(String.format("step %d   covered %.0f %%", step, 100.0 * visited / free));
    }

    private int colour(int column, int row) {
        return blocked[row][column] ? -2 : visitor[row][column] < 0 ? -1 : visitor[row][column] % TRAILS.length;
    }
}
