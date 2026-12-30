package frevo.problems;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("A crowd has to leave a building through a few exits. Every person runs a copy of the same controller and "
        + "sees only the direction of the nearest exit and which neighbouring cells are free. "
        + "Good evacuation emerges from the individuals getting out of each other's way.")
public class EmergencyExit extends SingleProblem {

    public enum Layout {
        /** A stadium with 72 people, a ring-shaped barrier and a gate on either side. */
        STADIUM,
        /** People, exits and obstacles scattered at random, different in every episode. */
        RANDOM
    }

    @Param("The building: a fixed stadium, or random rooms.")
    public Layout layout = Layout.STADIUM;

    @Param(value = "Time to get out, in steps.", min = 1)
    public int steps = 50;

    @Param(value = "RANDOM layout: side length of the square room in cells.", min = 4)
    public int size = 20;

    @Param(value = "RANDOM layout: number of people.", min = 1)
    public int agents = 10;

    @Param(value = "RANDOM layout: number of exits.", min = 1)
    public int exits = 5;

    @Param(value = "RANDOM layout: number of blocked cells.", min = 0)
    public int obstacles = 20;

    @Param(value = "RANDOM layout: rooms tried per evaluation.", min = 1)
    public int episodes = 10;

    private static final String[] STADIUM = { //
            "####################", //
            "#a.a.a.a.aa.a.a.a.a#", //
            "#.a.a.a.a..a.a.a.a.#", //
            "#a.a.a........a.a.a#", //
            "#.a.a...####...a.a.#", //
            "#a.a..##....##..a.a#", //
            "#.a..#........#..a.#", //
            "#a...#........#...a#", //
            "#...#..........#...#", //
            "E...#..........#...E", //
            "E...#..........#...E", //
            "#...#..........#...#", //
            "#a...#........#...a#", //
            "#.a..#........#..a.#", //
            "#a.a..##....##..a.a#", //
            "#.a.a...####...a.a.#", //
            "#a.a.a........a.a.a#", //
            "#.a.a.a.a..a.a.a.a.#", //
            "#a.a.a.a.aa.a.a.a.a#", //
            "####################" };

    private static final int[][] NEIGHBOURS = { { 0, -1 }, { 1, -1 }, { 1, 0 }, { 1, 1 }, { 0, 1 }, { -1, 1 },
            { -1, 0 }, { -1, -1 } }; // north, then clockwise

    private static final char FREE = '.', WALL = '#', EXIT = 'E', PERSON = 'a';

    private static final class Person {
        int x, y;
        double startDistance;
        int leftAt = -1;
        Controller brain;
    }

    private char[][] grid; // grid[y][x]
    private int width, height;
    private final List<Person> people = new ArrayList<>();
    private final List<int[]> exitCells = new ArrayList<>();

    @Override
    public int inputs() {
        return 10;
    }

    @Override
    public int outputs() {
        return 2;
    }

    @Override
    public String[] inputNames() {
        return new String[] { "exit direction x", "exit direction y", "north free", "north-east free", "east free",
                "south-east free", "south free", "south-west free", "west free", "north-west free" };
    }

    @Override
    public String[] outputNames() {
        return new String[] { "move x (0 = west, 1 = east)", "move y (0 = north, 1 = south)" };
    }

    /** The stadium is always the same, random rooms are new in every evaluation. */
    @Override
    public boolean noisy() {
        return layout == Layout.RANDOM;
    }

    @Override
    public double evaluate(Controller controller, Trial trial) {
        int rounds = layout == Layout.STADIUM ? 1 : episodes;
        double total = 0;
        int escaped = 0, crowd = 0;
        for (int round = 0; round < rounds; round++) {
            build(trial);
            for (Person p : people) {
                p.brain = controller.copy();
                p.startDistance = distanceToExit(p)[2];
            }
            for (int step = 0; step < steps; step++) {
                boolean anyoneLeft = false;
                for (Person p : people) {
                    if (p.leftAt >= 0)
                        continue;
                    anyoneLeft = true;
                    move(p, step);
                }
                if (trial.recording())
                    draw(trial, round, step);
                if (!anyoneLeft)
                    break;
            }
            // Out early scores up to 1, out late 0.5, not out up to 0.5 for the distance covered.
            for (Person p : people) {
                if (p.leftAt >= 0) {
                    total += 1 - 0.5 * p.leftAt / steps;
                    escaped++;
                } else {
                    total += 0.5 * Math.max(0, 1 - distanceToExit(p)[2] / p.startDistance);
                }
            }
            crowd += people.size();
        }
        trial.note("escaped", escaped);
        trial.note("people", crowd);
        trial.framesPerSecond(8);
        return total / crowd;
    }

    private void build(Trial trial) {
        people.clear();
        exitCells.clear();
        if (layout == Layout.STADIUM) {
            height = STADIUM.length;
            width = STADIUM[0].length();
            grid = new char[height][];
            for (int y = 0; y < height; y++)
                grid[y] = STADIUM[y].toCharArray();
        } else {
            width = height = size;
            grid = new char[height][width];
            List<int[]> cells = new ArrayList<>();
            for (int y = 0; y < height; y++)
                for (int x = 0; x < width; x++) {
                    grid[y][x] = FREE;
                    cells.add(new int[] { x, y });
                }
            Collections.shuffle(cells, trial.random);
            int next = 0;
            for (int i = 0; i < agents && next < cells.size(); i++, next++)
                grid[cells.get(next)[1]][cells.get(next)[0]] = PERSON;
            for (int i = 0; i < exits && next < cells.size(); i++, next++)
                grid[cells.get(next)[1]][cells.get(next)[0]] = EXIT;
            for (int i = 0; i < obstacles && next < cells.size(); i++, next++)
                grid[cells.get(next)[1]][cells.get(next)[0]] = WALL;
        }
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (grid[y][x] == EXIT)
                    exitCells.add(new int[] { x, y });
                if (grid[y][x] == PERSON) {
                    Person p = new Person();
                    p.x = x;
                    p.y = y;
                    people.add(p);
                }
            }
    }

    /** Offset to the nearest exit and its distance: {dx, dy, distance}. */
    private double[] distanceToExit(Person p) {
        double[] best = { 0, 0, Double.MAX_VALUE };
        for (int[] e : exitCells) {
            double d = Math.hypot(e[0] - p.x, e[1] - p.y);
            if (d < best[2])
                best = new double[] { e[0] - p.x, e[1] - p.y, d };
        }
        return best;
    }

    private boolean canEnter(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height && (grid[y][x] == FREE || grid[y][x] == EXIT);
    }

    private void move(Person p, int step) {
        double[] exit = distanceToExit(p);
        double[] in = new double[10];
        in[0] = exit[0] / width;
        in[1] = exit[1] / height;
        for (int n = 0; n < 8; n++)
            in[2 + n] = canEnter(p.x + NEIGHBOURS[n][0], p.y + NEIGHBOURS[n][1]) ? 1 : 0;
        double[] out = p.brain.step(in);
        int dx = (int) Math.round(2 * out[0] - 1), dy = (int) Math.round(2 * out[1] - 1);
        if ((dx == 0 && dy == 0) || !canEnter(p.x + dx, p.y + dy))
            return;
        grid[p.y][p.x] = FREE;
        p.x += dx;
        p.y += dy;
        if (grid[p.y][p.x] == EXIT)
            p.leftAt = step; // through the door and gone
        else
            grid[p.y][p.x] = PERSON;
    }

    private void draw(Trial trial, int round, int step) {
        Scene s = trial.frame(-0.5, -0.5, width + 0.5, height + 0.5);
        s.color("#f3f4f6").rect(0, 0, width, height);
        int inside = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (grid[y][x] == WALL)
                    s.color("#374151").rect(x, y, 1, 1);
                else if (grid[y][x] == EXIT)
                    s.color("#16a34a").rect(x, y, 1, 1);
                else if (grid[y][x] == PERSON) {
                    s.color("#2563eb").circle(x + 0.5, y + 0.5, 0.38);
                    inside++;
                }
            }
        s.caption("step " + (step + 1) + " of " + steps + "   " + inside + " of " + people.size() + " still inside"
                + (layout == Layout.RANDOM ? "   room " + (round + 1) : ""));
    }
}
