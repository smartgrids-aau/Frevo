# Extending FREVO

A component is **one Java class**. There is nothing to register and no
descriptor file: put the class into the matching package, and `./frevo list`
shows it.

| kind | extend | package |
|---|---|---|
| problem, one candidate at a time | `SingleProblem` | `frevo.problems` |
| problem, a game | `GameProblem` | `frevo.problems` |
| representation with a vector of numbers as genome | `VectorRepresentation` | `frevo.representations` |
| representation with any other genome | `Representation` | `frevo.representations` |
| method | `Method` | `frevo.methods` |
| ranking | `Ranking` | `frevo.rankings` |

    ./frevo new problem MyTask

creates a working example to start from (also for `representation`, `method`
and `ranking`).

## Settings

A public field with `@Param` is a setting. Its initial value is the default.
The command line, experiment files and the documentation all pick it up.

```java
@Param(value = "Length of an episode in steps.", min = 1)
public int steps = 100;

@Param("What the agent is rewarded for.")
public Goal goal = Goal.SPEED;          // an enum becomes a choice
```

Types: `int`, `long`, `double`, `boolean`, `String`, enums. `min` and `max`
are checked when the value is set. `@Info` on the class describes the
component; make its first sentence short, it is what `./frevo list` shows.

`fine = true` marks a setting that has a well-tested default and is rarely worth
changing. It is shown apart from the others, folded away in the workbench, so that
the few settings that matter stand out.

## Writing a problem

```java
@Info("Keep a ball in the air. The paddle sees where the ball is and decides where to move.")
public class Juggle extends SingleProblem {

    @Param(value = "Length of an episode in steps.", min = 1)
    public int steps = 400;

    @Override public int inputs()  { return 3; }   // ball x, ball y, paddle x
    @Override public int outputs() { return 1; }   // move left .. right
    @Override public boolean noisy() { return true; }   // the ball starts at random, see "Luck" below

    @Override
    public double evaluate(Controller controller, Trial trial) {
        double ballX = trial.random.nextDouble(), ballY = 1, speedX = 0.01, speedY = 0, paddle = 0.5;
        int bounces = 0;
        for (int step = 0; step < steps; step++) {
            double move = controller.step(new double[] { ballX, ballY, paddle })[0];
            paddle = Math.max(0, Math.min(1, paddle + (move - 0.5) * 0.06));
            speedY -= 0.002;
            ballX += speedX;
            ballY += speedY;
            if (ballX < 0 || ballX > 1) speedX = -speedX;
            if (ballY <= 0) {
                if (Math.abs(ballX - paddle) > 0.1) break;         // missed
                speedY = -speedY;
                speedX += (ballX - paddle) * 0.1;
                bounces++;
            }
            trial.frame(0, -1.1, 1, 0.1)                           // a picture for replays
                 .color("#2563eb").rect(paddle - 0.1, -0.02, 0.2, 0.04)
                 .color("#dc2626").circle(ballX, -ballY, 0.02)
                 .caption("bounces: " + bounces);
        }
        return bounces;
    }
}
```

The rules:

* **`evaluate` gets a fresh controller and returns the fitness** — higher is
  better. Outputs of a controller are always within 0..1; scale them as you
  need.
* **All randomness comes from `trial.random`.** That is what makes runs
  repeatable and gives every candidate of a generation the same conditions.
  Never use `Math.random()` or `new Random()`.
* **Every evaluation runs on its own instance** of your class, in parallel
  with others. Fields are fine for the state of the simulation; `static`
  fields that change are not.
* **Several agents with the same controller:** give each one
  `controller.copy()`, so every agent has its own memory.
* **Scale the inputs** to roughly −1..1. Evolution starts with small weights;
  a sensor that reports 0.003 or 3000 is hard to make use of.
* **Give evolution something to climb.** A fitness that is 0 until the task is
  solved gives no direction. Reward getting closer.
* Optional: `maxFitness()` stops a run when the task is solved,
  `inputNames()`/`outputNames()` label the interface, `trial.note(name, value)`
  reports numbers next to a replay.

### Luck

If the score depends on random numbers (`trial.random`) — a random start, a random
room — say so:

```java
@Override public boolean noisy() { return true; }
```

A good score may then be luck: survivors are tested again in every generation
instead of keeping the score they were lucky with, and the workbench offers to test
the winners on new situations. If it depends on a setting, return that condition
(`return episodes > 1;`). `ComponentsTest` finds problems that forget it.

### Drawing

`trial.frame(left, top, right, bottom)` starts a picture of that part of the
world (x to the right, y downwards) and returns a `Scene` with `color`,
`circle`, `rect`, `line`, `polygon`, `text` and `caption`. During evolution
the scene swallows everything at almost no cost; if a picture is expensive to
prepare, guard it with `if (trial.recording())`. Drawing must never change the
simulation — the tests check that.

### Games

Extend `GameProblem` and implement

```java
public double[] play(Controller[] players, Trial trial)   // one score per player
```

`players()` says how many take part (default 2). If the sides have different
jobs, return their names from `roles()` — then the problem is evolved with
`Coevolution`, one population per role. See `Pong` (symmetric) and
`PredatorPrey` (roles). Present the world to each side from its own point of
view (mirror it), so that one controller can play on either side.

## Writing a representation

For a controller that is defined by a list of numbers, extend
`VectorRepresentation`: say how many genes you need and how to compute
outputs from them. Mutation, crossover, copying and storing are inherited.

```java
@Info("One linear neuron per output.")
public class Perceptron extends VectorRepresentation {

    @Override protected int geneCount() { return outputs() * (inputs() + 1); }

    @Override public double[] step(double[] in) {
        double[] out = new double[outputs()];
        int g = 0;
        for (int o = 0; o < out.length; o++) {
            double sum = genes[g++];
            for (double v : in) sum += genes[g++] * v;
            out[o] = sigmoid(sum);
        }
        return out;
    }

    @Override public void reset() { }      // nothing to forget
}
```

If the controller has memory (a state that carries over between steps), clear
it in `reset()`. Override `group(gene)` to tell crossover which genes belong
together, for instance all weights of one neuron.

For other genomes (see `MealyMachine`) extend `Representation` and implement
`randomize`, `vary` (mutation), `recombine` (crossover), `distance`, `save`
and `load`.

### Making it exportable

`frevo export` writes controllers as source code in six languages. A
representation takes part by describing once, in `model()`, what its `step`
computes — not in a programming language but as a small data structure
(`frevo.export.Model`): constant tables, variables that survive between
steps, and the statements of one step. The generators for all languages work
from that.

```java
import static frevo.export.Model.*;

    @Override public Model model() {
        Model m = new Model("Perceptron", inputs(), outputs());
        Var weights = m.table("weights", genes);          // a constant array
        Var sum = m.local("sum");                         // a number used within a step
        Var o = m.index("o"), i = m.index("i"), g = m.index("g");   // integers
        m.add(set(g, num(0)),
              loop(o, 0, outputs(),
                  set(sum, at(weights, g)), next(g),
                  loop(i, 0, inputs(),
                      set(sum, plus(get(sum), times(at(weights, g), in(i)))), next(g)),
                  set(out(o), logistic(get(sum)))));
        return m;
    }
```

Memory is declared with `m.state(name, size)` (an array that starts at zero
and is cleared by reset) or `m.stateIndex(name, start)` (an integer). There
are `when(condition, …)` for branches, `select(condition, a, b)`, `minus`,
`over`, `greater`, `clamp` and `call("tanh", x)`; `RecurrentNet` and
`MealyMachine` are short examples of each.

You cannot get this wrong silently: whenever a controller is exported, its
model is run next to the controller on a series of inputs, and the export
refuses to produce code if the two disagree. `ExportTest` does the same for
every representation it knows — add yours to its list — and compiles and runs
the generated code with the compilers it finds.

A representation without `model()` works everywhere except in the export.

## Writing a method

```java
public void run(Evolution evolution) {
    List<Representation> population = evolution.create(50);     // random candidates
    while (true) {
        evolution.evaluate(population);                          // fitness assigned, best first
        if (!evolution.next(population)) return;                 // statistics; false = stop
        population = ...;                                        // your next generation
    }
}
```

Work with candidates only through `copy()`, `mutate(random)`,
`crossover(other, random)`, `fitness()` and `distance(other)`, and take random
numbers from `evolution.random()`. Then the method works with every
representation. `GA` is the model to read; `Coevolution` shows a method with
several populations that organises its own games.

## Testing

`mvn verify` runs contract tests against *every* component in the catalogue,
including yours: representations must keep outputs in range, copy and store
faithfully and honour `reset()`; problems must be repeatable, name their
interface and draw without side effects. A new component that passes them
behaves the way the framework expects.
