package frevo.problems.predatorprey;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import frevo.core.Controller;

/**
 * A predator-prey ecosystem on a hexagonal grid: grass grows, prey graze,
 * predators hunt, both breed and starve.
 *
 * <p>After Ernest Subotic, "Co-Evolution of Predator-Prey Behaviour in a
 * Hexagonal Ecosystem for Deployable Game AI", master thesis, Alpen-Adria-
 * Universitaet Klagenfurt, 2026 (delta version with the corrections of its
 * section 5.7). This class is the simulation only and knows nothing about
 * evolution, so it can also drive a game.
 */
public class HexWorld {

    /** All tunable numbers of the world. Defaults follow the thesis. */
    public static class Settings {
        public int gridRadius = 7;
        public int predators = 4;
        public int prey = 15;
        public int maxPredators = 20;
        public int maxPrey = 60;
        public int maximumSteps = 500;
        public double initialEnergy = 100;
        /** Energy cap (section 5.7.2); also the scale of the energy sensor. */
        public double maximumEnergy = 200;
        public double energyDecayPredator = 2.0;
        public double energyDecayPrey = 1.0;
        public double energyGainCatch = 40;
        /** Grass units removed by one bite. */
        public int foodEatAmount = 30;
        /** Energy a prey gains from one full bite. */
        public double foodEnergyGain = 15;
        public int foodInitMin = 0;
        public int foodInitMax = 50;
        /** true: the left and right border are connected (cylinder). */
        public boolean wrapHorizontal = false;
        /**
         * true: a predator catches only the prey it tried to step onto; false:
         * any prey next to a predator is caught (the thesis' original rule).
         */
        public boolean activeCatch = false;
        /** Share of cells that only prey may enter and where prey cannot be caught. */
        public double refugeFraction = 0;
    }

    public static final int FOOD_MAX = 100;
    static final int FOOD_SPREAD_THRESHOLD = 80;
    static final double FOOD_GROWTH_RATE = 0.08;
    static final double PREDATOR_REPRODUCTION_THRESHOLD = 80;
    static final double PREY_REPRODUCTION_THRESHOLD = 30;
    static final double REPRODUCTION_ENERGY_RATE = 0.08;
    /** How far the direction sensors look. */
    public static final int SENSOR_RANGE = 3;
    /** Outputs must exceed this to trigger an action; otherwise the agent rests. */
    static final double ACTION_THRESHOLD = 0.1;

    /** Axial (q, r) offsets of the six neighbours; the index is the move action. */
    public static final int[][] DIRECTIONS = { { 1, 0 }, { 1, -1 }, { 0, -1 }, { -1, 0 }, { -1, 1 }, { 0, 1 } };

    public static final int ACTION_STAY = -1;
    public static final int ACTION_EAT = 6;
    public static final int OUTPUTS = 7;

    public enum Role {
        PREDATOR, PREY
    }

    public static class Agent {
        public final Role role;
        public int q, r;
        public double energy;
        public boolean alive = true;
        double reproduction;
        int action = ACTION_STAY;
        /** Steps this agent has lived. */
        public int age;
        /** Its own controller, so it can have a memory of its own; null acts randomly. */
        Controller brain;

        Agent(Role role, int q, int r, double energy) {
            this.role = role;
            this.q = q;
            this.r = r;
            this.energy = energy;
        }
    }

    public final Settings settings;
    private final Random random;
    private final int radius;
    private final int width;
    private final int[] food;
    private final int[] nextFood;
    private final boolean[] valid;
    private final boolean[] refuge;
    private final Agent[] occupant;
    public final List<Agent> predators = new ArrayList<>();
    public final List<Agent> prey = new ArrayList<>();
    private final Controller predatorBrain;
    private final Controller preyBrain;

    public int step;
    public int catches;
    public int bites;
    /** Sum over all steps of the number of living agents of that species. */
    public long preyAliveSteps, predatorAliveSteps;
    /** Sum of (1 - energy/initialEnergy) at the moment of each catch: the thesis' original predator score. */
    public double hungryCatchScore;
    public int minimumPredators, minimumPrey;

    /**
     * @param predatorBrain every predator gets a copy of this controller; null for random behaviour
     * @param preyBrain     every prey gets a copy of this controller; null for random behaviour
     */
    public HexWorld(Settings settings, Controller predatorBrain, Controller preyBrain, Random random) {
        this.settings = settings;
        this.random = random;
        this.predatorBrain = predatorBrain;
        this.preyBrain = preyBrain;
        this.radius = settings.gridRadius;
        this.width = 2 * radius + 1;
        this.food = new int[width * width];
        this.nextFood = new int[width * width];
        this.valid = new boolean[width * width];
        this.refuge = new boolean[width * width];
        this.occupant = new Agent[width * width];

        List<Integer> cells = new ArrayList<>();
        for (int q = -radius; q <= radius; q++) {
            for (int r = Math.max(-radius, -q - radius); r <= Math.min(radius, -q + radius); r++) {
                int c = index(q, r);
                valid[c] = true;
                cells.add(c);
                int range = settings.foodInitMax - settings.foodInitMin;
                food[c] = Math.min(FOOD_MAX, settings.foodInitMin + (range > 0 ? random.nextInt(range + 1) : 0));
            }
        }
        Collections.shuffle(cells, random);
        int next = 0;
        int refuges = (int) Math.round(settings.refugeFraction * cells.size());
        for (int i = 0; i < refuges; i++)
            refuge[cells.get(next++)] = true;
        Collections.shuffle(cells, random);
        next = 0;
        for (int placed = 0; placed < settings.predators && next < cells.size(); next++) {
            int c = cells.get(next);
            if (refuge[c])
                continue;
            spawn(Role.PREDATOR, c, settings.initialEnergy);
            placed++;
        }
        for (int placed = 0; placed < settings.prey && next < cells.size(); next++) {
            spawn(Role.PREY, cells.get(next), settings.initialEnergy);
            placed++;
        }
        minimumPredators = predators.size();
        minimumPrey = prey.size();
    }

    // ---------------------------------------------------------------- grid

    private int index(int q, int r) {
        return (q + radius) * width + (r + radius);
    }

    public boolean inBounds(int q, int r) {
        return Math.abs(q) <= radius && Math.abs(r) <= radius && Math.abs(q + r) <= radius;
    }

    /**
     * Resolves the cell (q, r), applying the horizontal wrap-around if enabled.
     *
     * @return the cell index or -1 if the cell is outside the world
     */
    private int cell(int q, int r) {
        if (inBounds(q, r))
            return index(q, r);
        if (!settings.wrapHorizontal || Math.abs(r) > radius)
            return -1;
        int qMin = Math.max(-radius, -r - radius);
        int qMax = Math.min(radius, -r + radius);
        int span = qMax - qMin + 1;
        int wrapped = qMin + (((q - qMin) % span) + span) % span;
        return index(wrapped, r);
    }

    public int getRadius() {
        return radius;
    }

    public int getFood(int q, int r) {
        return food[index(q, r)];
    }

    public boolean isRefuge(int q, int r) {
        return refuge[index(q, r)];
    }

    public static int distance(int q1, int r1, int q2, int r2) {
        return (Math.abs(q1 - q2) + Math.abs(q1 + r1 - q2 - r2) + Math.abs(r1 - r2)) / 2;
    }

    private Agent spawn(Role role, int c, double energy) {
        Agent a = new Agent(role, c / width - radius, c % width - radius, energy);
        Controller species = role == Role.PREDATOR ? predatorBrain : preyBrain;
        a.brain = species == null ? null : species.copy();
        occupant[c] = a;
        (role == Role.PREDATOR ? predators : prey).add(a);
        return a;
    }

    private void kill(Agent a) {
        a.alive = false;
        occupant[index(a.q, a.r)] = null;
    }

    // ------------------------------------------------------------- sensors

    /**
     * For each direction the offsets (dq, dr, distance) of the cells in that
     * direction's 120 degree cone up to SENSOR_RANGE: one step in the direction,
     * then steps in the same or the two adjacent directions (the search of the
     * thesis' delta version).
     */
    private static final int[][][] CONES = buildCones();

    private static int[][][] buildCones() {
        int[][][] cones = new int[6][][];
        for (int d = 0; d < 6; d++) {
            List<int[]> cells = new ArrayList<>();
            collect(cells, DIRECTIONS[d][0], DIRECTIONS[d][1], d, 1);
            cones[d] = cells.toArray(new int[0][]);
        }
        return cones;
    }

    private static void collect(List<int[]> cells, int q, int r, int direction, int depth) {
        boolean known = false;
        for (int[] c : cells)
            known |= c[0] == q && c[1] == r;
        if (!known)
            cells.add(new int[] { q, r, distance(0, 0, q, r) });
        if (depth == SENSOR_RANGE)
            return;
        for (int turn = -1; turn <= 1; turn++) {
            int d = (direction + turn + 6) % 6;
            collect(cells, q + DIRECTIONS[d][0], r + DIRECTIONS[d][1], direction, depth + 1);
        }
    }

    /** Number of sensor values an agent receives. */
    public static int sensorCount(Settings s) {
        return s.refugeFraction > 0 ? 23 : 16;
    }

    /**
     * Bounded sensors (thesis section 5.7.3), all within [0, 1]:
     * <ol start="0">
     * <li>own q position</li>
     * <li>own r position</li>
     * <li>own energy</li>
     * <li>grass on the own cell</li>
     * <li>(4..15) for each of the six directions: proximity of the nearest prey
     * and of the nearest predator in that direction; 1 = adjacent, 0 = none
     * within three cells</li>
     * <li>(16..22, only with refuges) own cell is a refuge; refuge in each of
     * the six neighbouring cells</li>
     * </ol>
     */
    public double[] sense(Agent a) {
        double[] s = new double[sensorCount(settings)];
        s[0] = (a.q + radius) / (2.0 * radius);
        s[1] = (a.r + radius) / (2.0 * radius);
        s[2] = a.energy / settings.maximumEnergy;
        s[3] = food[index(a.q, a.r)] / (double) FOOD_MAX;
        for (int d = 0; d < 6; d++) {
            double preyNear = 0, predatorNear = 0;
            for (int[] offset : CONES[d]) {
                int c = cell(a.q + offset[0], a.r + offset[1]);
                if (c < 0 || occupant[c] == null)
                    continue;
                double proximity = (SENSOR_RANGE + 1 - offset[2]) / (double) SENSOR_RANGE;
                if (occupant[c].role == Role.PREY)
                    preyNear = Math.max(preyNear, proximity);
                else
                    predatorNear = Math.max(predatorNear, proximity);
            }
            s[4 + 2 * d] = preyNear;
            s[5 + 2 * d] = predatorNear;
        }
        if (s.length > 16) {
            s[16] = refuge[index(a.q, a.r)] ? 1 : 0;
            for (int d = 0; d < 6; d++) {
                int c = cell(a.q + DIRECTIONS[d][0], a.r + DIRECTIONS[d][1]);
                s[17 + d] = c >= 0 && refuge[c] ? 1 : 0;
            }
        }
        return s;
    }

    // -------------------------------------------------------------- acting

    /**
     * Picks the action with the highest output above the threshold. Ties are
     * broken at random (thesis section 5.7.2): the earlier "first one wins"
     * rule sent 90 % of all moves into directions 0 and 1.
     */
    int decode(double[] out, Role role) {
        int options = role == Role.PREY ? OUTPUTS : 6;
        double best = ACTION_THRESHOLD;
        int ties = 0, action = ACTION_STAY;
        for (int i = 0; i < Math.min(options, out.length); i++) {
            if (out[i] > best) {
                best = out[i];
                action = i;
                ties = 1;
            } else if (out[i] == best && action != ACTION_STAY) {
                ties++;
                if (random.nextInt(ties) == 0)
                    action = i;
            }
        }
        return action;
    }

    private int randomAction(Agent a) {
        if (a.role == Role.PREY && food[index(a.q, a.r)] > 0 && random.nextDouble() < 0.3)
            return ACTION_EAT;
        return random.nextInt(6);
    }

    public boolean isRunning() {
        return step < settings.maximumSteps && living(prey) > 0 && living(predators) > 0;
    }

    public static int living(List<Agent> agents) {
        int n = 0;
        for (Agent a : agents)
            if (a.alive)
                n++;
        return n;
    }

    /** Advances the world by one step: decide, eat, move, decay, catch, breed, grow. */
    public void step() {
        decide(predators);
        decide(prey);

        for (Agent a : prey) {
            if (!a.alive || a.action != ACTION_EAT)
                continue;
            int c = index(a.q, a.r);
            int eaten = Math.min(food[c], settings.foodEatAmount);
            food[c] -= eaten;
            if (eaten > 0) {
                gain(a, settings.foodEnergyGain * eaten / settings.foodEatAmount);
                bites++;
            }
        }
        if (!settings.activeCatch) {
            move(predators);
            move(prey);
        } else {
            // The hunt has to happen before the prey moves away.
            for (Agent p : predators) {
                if (!p.alive || p.action < 0 || p.action > 5)
                    continue;
                int c = cell(p.q + DIRECTIONS[p.action][0], p.r + DIRECTIONS[p.action][1]);
                if (c >= 0 && occupant[c] != null && occupant[c].role == Role.PREY && !refuge[c])
                    catchPrey(p, occupant[c]);
            }
            move(predators);
            move(prey);
        }

        decay(predators, settings.energyDecayPredator);
        decay(prey, settings.energyDecayPrey);

        if (!settings.activeCatch) {
            for (Agent p : predators) {
                if (!p.alive)
                    continue;
                for (int d = 0; d < 6; d++) {
                    int c = cell(p.q + DIRECTIONS[d][0], p.r + DIRECTIONS[d][1]);
                    if (c >= 0 && occupant[c] != null && occupant[c].role == Role.PREY && !refuge[c]) {
                        catchPrey(p, occupant[c]);
                        break; // one catch per predator and step
                    }
                }
            }
        }

        reproduce(predators, PREDATOR_REPRODUCTION_THRESHOLD, settings.maxPredators);
        reproduce(prey, PREY_REPRODUCTION_THRESHOLD, settings.maxPrey);
        growFood();

        int livingPredators = living(predators), livingPrey = living(prey);
        predatorAliveSteps += livingPredators;
        preyAliveSteps += livingPrey;
        minimumPredators = Math.min(minimumPredators, livingPredators);
        minimumPrey = Math.min(minimumPrey, livingPrey);
        step++;
    }

    private void decide(List<Agent> agents) {
        for (Agent a : agents) {
            if (!a.alive)
                continue;
            a.age++;
            a.action = a.brain == null ? randomAction(a) : decode(a.brain.step(sense(a)), a.role);
        }
    }

    private void move(List<Agent> agents) {
        for (Agent a : agents) {
            if (!a.alive || a.action < 0 || a.action > 5)
                continue;
            int c = cell(a.q + DIRECTIONS[a.action][0], a.r + DIRECTIONS[a.action][1]);
            if (c < 0 || occupant[c] != null || (refuge[c] && a.role == Role.PREDATOR))
                continue;
            occupant[index(a.q, a.r)] = null;
            a.q = c / width - radius;
            a.r = c % width - radius;
            occupant[c] = a;
        }
    }

    private void gain(Agent a, double energy) {
        a.energy = Math.min(settings.maximumEnergy, a.energy + energy);
    }

    private void decay(List<Agent> agents, double amount) {
        for (Agent a : agents) {
            if (!a.alive)
                continue;
            a.energy -= amount;
            if (a.energy <= 0)
                kill(a);
        }
    }

    private void catchPrey(Agent predator, Agent victim) {
        hungryCatchScore += Math.max(0, 1 - predator.energy / settings.initialEnergy);
        kill(victim);
        gain(predator, settings.energyGainCatch);
        catches++;
    }

    private void reproduce(List<Agent> agents, double threshold, int limit) {
        int count = agents.size();
        int alive = living(agents);
        for (int i = 0; i < count && alive < limit; i++) {
            Agent a = agents.get(i);
            if (!a.alive)
                continue;
            a.reproduction += a.energy / settings.initialEnergy * REPRODUCTION_ENERGY_RATE * threshold;
            if (a.reproduction < threshold)
                continue;
            a.reproduction = 0;
            List<Integer> free = new ArrayList<>();
            for (int d = 0; d < 6; d++) {
                int c = cell(a.q + DIRECTIONS[d][0], a.r + DIRECTIONS[d][1]);
                if (c >= 0 && occupant[c] == null && !(refuge[c] && a.role == Role.PREDATOR))
                    free.add(c);
            }
            if (free.isEmpty())
                continue;
            // Parent and offspring share the parent's energy. (In the thesis the
            // parent kept all of its own, so every birth created energy and the
            // populations simply grew to their limits.)
            a.energy *= 0.5;
            spawn(a.role, free.get(random.nextInt(free.size())), a.energy);
            alive++;
        }
    }

    /** Logistic growth plus spreading from lush neighbours; all cells see last step's values. */
    private void growFood() {
        for (int q = -radius; q <= radius; q++) {
            for (int r = Math.max(-radius, -q - radius); r <= Math.min(radius, -q + radius); r++) {
                int c = index(q, r);
                double gain = FOOD_GROWTH_RATE * food[c] * (1.0 - food[c] / (double) FOOD_MAX);
                for (int d = 0; d < 6; d++) {
                    int n = cell(q + DIRECTIONS[d][0], r + DIRECTIONS[d][1]);
                    if (n >= 0 && food[n] >= FOOD_SPREAD_THRESHOLD)
                        gain += food[n] / (double) FOOD_SPREAD_THRESHOLD;
                }
                nextFood[c] = Math.min(FOOD_MAX, food[c] + (int) gain);
            }
        }
        System.arraycopy(nextFood, 0, food, 0, food.length);
    }

    /** Draws the world: grass in shades of green, prey white, predators red, refuges outlined in blue. */
    public void draw(frevo.core.Scene scene) {
        double h = Math.sqrt(3) / 2; // horizontal distance of neighbouring cells is sqrt(3), vertical 1.5
        for (int q = -radius; q <= radius; q++) {
            for (int r = Math.max(-radius, -q - radius); r <= Math.min(radius, -q + radius); r++) {
                double cx = Math.sqrt(3) * (q + r / 2.0), cy = 1.5 * r;
                int c = index(q, r);
                if (refuge[c])
                    scene.color("#60a5fa").polygon(hexagon(cx, cy, 1.0, h));
                int g = food[c] * 255 / FOOD_MAX;
                scene.color(String.format("#%02x%02x%02x", 58 - g * 20 / 255, 52 + g * 110 / 255, 44 + g * 10 / 255))
                        .polygon(hexagon(cx, cy, refuge[c] ? 0.8 : 0.94, h));
                Agent a = occupant[c];
                if (a != null)
                    scene.color(a.role == Role.PREY ? "#f5f5f0" : "#e14637").circle(cx, cy,
                            0.35 + 0.3 * Math.min(1, a.energy / settings.maximumEnergy));
            }
        }
    }

    private static double[] hexagon(double cx, double cy, double size, double h) {
        return new double[] { cx, cy - size, cx + h * size, cy - size / 2, cx + h * size, cy + size / 2, cx,
                cy + size, cx - h * size, cy + size / 2, cx - h * size, cy - size / 2 };
    }

    /** Runs the world until one species is extinct or the step limit is reached. */
    public void run() {
        while (isRunning())
            step();
    }

    // ------------------------------------------------------------- fitness

    /**
     * Survival score of a species (thesis section 5.7.5): the alive-steps of
     * all its members. When the run ends early because the other species died
     * out, each survivor is credited only with the steps it could still live:
     * a predator without prey lasts energy/decay steps, prey without predators
     * lasts until the step limit.
     */
    public double survivalScore(Role role) {
        double score = role == Role.PREDATOR ? predatorAliveSteps : preyAliveSteps;
        int remaining = settings.maximumSteps - step;
        if (remaining <= 0)
            return score;
        if (role == Role.PREDATOR) {
            for (Agent a : predators)
                if (a.alive)
                    score += Math.min(a.energy / settings.energyDecayPredator, remaining);
        } else {
            score += (double) living(prey) * remaining;
        }
        return score;
    }
}
