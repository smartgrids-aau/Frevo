package frevo.representations;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import frevo.core.Info;
import frevo.core.Json;
import frevo.core.Param;
import frevo.core.Representation;
import static frevo.export.Model.*;
import frevo.export.Model.Var;
import frevo.export.Model;

@Info("A finite state machine instead of a neural network. In each state the machine looks at one sensor, compares it "
        + "with a threshold, and depending on the result picks one of two sets of actions and moves to one of two "
        + "states. Which sensor, the thresholds, the actions and the wiring are all evolved. Easy to read and to "
        + "run on the smallest hardware.")
public class MealyMachine extends Representation {

    @Param(value = "Number of states.", min = 1)
    public int states = 6;

    @Param(value = "Sensor tests (state changes) per decision. With one test a decision can depend on a single sensor "
            + "plus what the machine remembers; more tests let it combine sensors.", min = 1)
    public int tests = 3;

    @Param(value = "Probability of each part of a state (sensor, threshold, wiring, an action) to change in a mutation.", min = 0, max = 1)
    public double mutationRate = 0.15;

    /** One state: test one input, then act and move on according to the outcome. */
    private static final class State {
        int input; // which sensor is tested
        double threshold; // the test is: sensor value > threshold
        int[] next = new int[2]; // next state if the test fails [0] / holds [1]
        double[][] actions; // outputs if the test fails [0] / holds [1]

        State copy() {
            State s = new State();
            s.input = input;
            s.threshold = threshold;
            s.next = next.clone();
            s.actions = new double[][] { actions[0].clone(), actions[1].clone() };
            return s;
        }
    }

    private State[] machine;
    private int current; // the machine starts in state 0

    @Override
    protected void randomize(Random random) {
        machine = new State[states];
        for (int i = 0; i < states; i++) {
            State s = new State();
            s.input = random.nextInt(inputs());
            s.threshold = random.nextDouble() * 2 - 1;
            s.next = new int[] { random.nextInt(states), random.nextInt(states) };
            s.actions = new double[2][outputs()];
            for (double[] a : s.actions)
                for (int o = 0; o < a.length; o++)
                    a[o] = random.nextDouble();
            machine[i] = s;
        }
    }

    @Override
    public double[] step(double[] inputs) {
        double[] actions = null;
        for (int test = 0; test < tests; test++) {
            State s = machine[current];
            int outcome = inputs[s.input] > s.threshold ? 1 : 0;
            current = s.next[outcome];
            actions = s.actions[outcome];
        }
        return actions.clone(); // the actions of the last transition count
    }

    @Override
    public void reset() {
        current = 0;
    }

    @Override
    protected void vary(Random random, double strength) {
        double rate = rate(mutationRate);
        boolean changed = rate <= 0;
        while (!changed) { // a mutation must mutate
            for (State s : machine) {
                if (random.nextDouble() < rate) {
                    s.input = random.nextInt(inputs());
                    changed = true;
                }
                if (random.nextDouble() < rate) {
                    s.threshold += random.nextGaussian() * strength;
                    changed = true;
                }
                for (int outcome = 0; outcome < 2; outcome++) {
                    if (random.nextDouble() < rate) {
                        s.next[outcome] = random.nextInt(states);
                        changed = true;
                    }
                    for (int o = 0; o < s.actions[outcome].length; o++)
                        if (random.nextDouble() < rate) {
                            double a = s.actions[outcome][o] + random.nextGaussian() * strength;
                            s.actions[outcome][o] = Math.max(0, Math.min(1, a));
                            changed = true;
                        }
                }
            }
        }
    }

    /** Each state is taken as a whole from one of the two parents. */
    @Override
    protected void recombine(Representation other, Random random) {
        State[] theirs = ((MealyMachine) other).machine;
        for (int i = 0; i < machine.length; i++)
            if (random.nextBoolean())
                machine[i] = theirs[i].copy();
    }

    /** Share of the machine that differs: wiring and tested sensors count fully, thresholds and actions by amount. */
    @Override
    public double distance(Representation other) {
        State[] theirs = ((MealyMachine) other).machine;
        double sum = 0;
        int parts = 0;
        for (int i = 0; i < machine.length; i++) {
            State a = machine[i], b = theirs[i];
            sum += (a.input != b.input ? 1 : 0) + Math.min(1, Math.abs(a.threshold - b.threshold));
            parts += 2;
            for (int outcome = 0; outcome < 2; outcome++) {
                sum += a.next[outcome] != b.next[outcome] ? 1 : 0;
                parts++;
                for (int o = 0; o < a.actions[outcome].length; o++, parts++)
                    sum += Math.abs(a.actions[outcome][o] - b.actions[outcome][o]);
            }
        }
        return sum / parts;
    }

    @Override
    public Representation copy() {
        MealyMachine copy = (MealyMachine) blank();
        copy.machine = new State[machine.length];
        for (int i = 0; i < machine.length; i++)
            copy.machine[i] = machine[i].copy();
        copy.setFitness(fitness());
        return copy;
    }

    @Override
    public Object save() {
        List<Object> list = new ArrayList<>();
        for (State s : machine)
            list.add(Json.object("input", s.input, "threshold", s.threshold, "next", s.next, "actions",
                    List.of(s.actions[0], s.actions[1])));
        return list;
    }

    @Override
    public void load(Object genome) {
        List<Object> list = Json.list(genome);
        machine = new State[list.size()];
        for (int i = 0; i < machine.length; i++) {
            Map<String, Object> data = Json.map(list.get(i));
            State s = new State();
            s.input = (int) Json.number(data.get("input"));
            s.threshold = Json.number(data.get("threshold"));
            s.next = Json.ints(data.get("next"));
            List<Object> actions = Json.list(data.get("actions"));
            s.actions = new double[][] { Json.doubles(actions.get(0)), Json.doubles(actions.get(1)) };
            machine[i] = s;
        }
    }

    @Override
    public Model model() {
        int out = outputs();
        int[] sensor = new int[machine.length], next = new int[machine.length * 2];
        double[] threshold = new double[machine.length], actions = new double[machine.length * 2 * out];
        for (int s = 0; s < machine.length; s++) {
            sensor[s] = machine[s].input;
            threshold[s] = machine[s].threshold;
            for (int outcome = 0; outcome < 2; outcome++) {
                next[s * 2 + outcome] = machine[s].next[outcome];
                System.arraycopy(machine[s].actions[outcome], 0, actions, (s * 2 + outcome) * out, out);
            }
        }
        Model m = new Model("MealyMachine", inputs(), out);
        m.note("A state machine with " + machine.length + " states. In each state one sensor is compared with a "
                + "threshold; the outcome (0 or 1) selects the actions and the next state. " + tests
                + " such tests are made per decision.");
        Var sensors = m.table("sensor", sensor), thresholds = m.table("threshold", threshold);
        Var following = m.table("next_state", next), action = m.table("actions", actions);
        Var state = m.stateIndex("state", 0), row = m.index("row"), test = m.index("test"), o = m.index("o");
        m.add(loop(test, 0, tests,
                set(row, plus(times(get(state), num(2)),
                        select(greater(in(at(sensors, state)), at(thresholds, state)), num(1), num(0)))),
                loop(o, 0, out, set(out(o), at(action, plus(times(get(row), num(out)), get(o))))),
                set(state, at(following, row))));
        return m;
    }

    @Override
    public String summary() {
        return "MealyMachine, " + machine.length + " states";
    }

    /** The machine as a readable table, one line per state. */
    @Override
    public String toString() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < machine.length; i++) {
            State s = machine[i];
            text.append(String.format("state %d: if in%d > %.2f then %s -> state %d else %s -> state %d%n", i, s.input,
                    s.threshold, java.util.Arrays.toString(s.actions[1]), s.next[1],
                    java.util.Arrays.toString(s.actions[0]), s.next[0]));
        }
        return text.toString();
    }
}
