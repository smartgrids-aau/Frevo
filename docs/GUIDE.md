# Using FREVO

## The idea in one minute

You have a task that can be simulated and scored — a **problem**. You want a
controller for it: something that reads sensor values and returns actions.
Instead of programming the controller you let evolution find it:

1. create a population of random controllers of some kind (the
   **representation**, for instance a small neural network),
2. try each one in the simulation and note its score (the **ranking**
   organises this),
3. keep the good ones, vary them, and repeat (the **method**).

FREVO keeps these four parts separate. The problem does not know what kind of
controller it is testing; the method does not know what the genes mean. That
is why any combination can be run and compared.

## The workbench

    ./frevo ui

opens FREVO in the browser (nothing is installed; the page is served by FREVO
itself, on this computer only). Everything below can be done there:

![Setting up an experiment](images/workbench-setup.png)

* **New experiment** — pick a problem, a representation and a method from
  cards that say what each one is; their settings unfold with descriptions and
  are checked as you type. Tick *compare several* to select more than one
  representation or method. The experiment is also shown as text; the two
  views follow each other, and the text is what `./frevo run` reads.
* **Runs** — progress and the fitness curve while it runs; *Watch the current
  champion* replays the best candidate so far without disturbing the run.
  Pause, resume, stop.
* **Results** — all stored results, also those made on the command line: the
  comparison table, convergence and spread charts, and for every run the
  replay of any final candidate or of the champion as of an earlier
  generation.

![Results of a comparison](images/workbench-results.png)

  If the situations of a problem change from generation to generation (`Light`,
  `Fireflies`, `TMaze`, random rooms), the best score of a run is partly luck. The
  page then offers *Test the winners again*: the best candidate of every run on
  100 situations it has not seen. Compare by that number.

![The winners tested again](images/workbench-retest.png)

* **Components** — the catalogue as a reference.

On a remote machine: `./frevo ui --port 8080 --no-browser`, then forward the
port (`ssh -L 8080:localhost:8080 …`). The workbench listens on the local
interface only and has no user accounts; do not expose the port.

The command line stays complete: everything the workbench does is one of the
commands below, and results are shared between the two.

## Running an experiment

    ./frevo run experiments/light.frevo

prints one line per generation and stores the result in `results/light/`:

    results/light/experiment.frevo     the experiment with every setting spelled out
    results/light/run-000.json         the run: statistics, champions, final population

Without a file:

    ./frevo run problem=Light representation=SpikingNet method.generations=50

Useful options: `--quiet` (summary only), `--out <dir>` (where to store).

### Experiment files

One `key = value` per line; `#` starts a comment.

| key | meaning | default |
|---|---|---|
| `problem` | the task (required) | |
| `representation` | the kind of controller | `FeedForwardNet` |
| `method` | the optimiser | `GA` |
| `ranking` | how candidates are compared | `Absolute`, or `SwissTournament` for games |
| `<part>.<setting>` | a setting of that component, e.g. `method.population = 100` | the component's default |
| `runs` | number of independent runs | `1` |
| `seed` | seed of the first run; run *i* uses `seed + i` | `1` |
| `threads` | evaluation threads, `0` = one per processor | `0` |
| `budget` | evaluations after which a run stops, `0` = no limit; use it to compare methods or population sizes at equal cost | `0` |
| `name` | name of the experiment and its result folder | the file name |

`./frevo info <component>` lists the settings of a component, and
[COMPONENTS.md](COMPONENTS.md) has them all. Mistyped names are rejected with
the list of valid ones; values are checked against their type and range.

### The size of a mutation

How hard a candidate is mutated is a setting of the *representation*:
`representation.mutationStrength` (default 0.6, a share of the weight range) and,
for networks, `representation.mutationRate` (share of the genes that change). A
*method* that mutates (`GA`, `CellularEA`, `NEAT`, `Coevolution`) has a multiplier,
`method.mutationScale`, because its best strength can differ from the
representation's and depends on its population: `GA` and `CellularEA` do best
with 1.67 (a strength of 1.0); `NEAT` is indifferent between 0.25 and 1 and
worse at 1.67; 0.25 is clearly too small for `GA` and `CellularEA`
([STAGE6.md](STAGE6.md), sections 4, 11 and 12). The strength can go up to 4; 1.0 is
the best value found for `GA` and `CellularEA`, and above it quality falls.

The share of genes that change is `representation.mutationRate`, and a method has
the multiplier `method.rateScale` for it (1 for all). The best value depends on
the network: 0.3 helps a spiking network a lot and ruins a small growing one. The GA and the
cellular algorithm adapt the rate themselves, which is the default (`method.rateAdaptation = MEAN`; the
result file gets a `rate` column; `OFF` fixes it): over all networks of the benchmark it was on
average the best of fixed 1, fixed 0.3 and itself, and it never failed badly; a rate measured for
the network at hand can still be better. The groups of offspring are rated by their mean gain,
not by the best one ([STAGE6.md](STAGE6.md), sections 13 and 14).

### Same seed, same result

A run is determined by the experiment and its seed. Running it again gives
exactly the same numbers, on one thread or on sixteen. To get a different
run, change the seed; to get several, set `runs`.

Within one generation all candidates are tested under the same random
conditions (the same lamp positions, the same starting angles), so they are
compared fairly. The conditions change from generation to generation, so
controllers cannot specialise on one lucky situation.

## Looking at results

    ./frevo show results/light/run-000.json           # summary
    ./frevo show results/light/run-000.json --csv     # statistics per generation

The statistics columns are `generation`, `evaluations` (simulations so far),
`seconds`, and per population `best`, `mean`, `deviation` (of the fitness) and
`diversity` (how different the genomes are from the best one).

The result file is plain JSON and holds everything: the experiment, the
statistics, the final population with all genomes, and the *champions* — the
best candidate each time a new one took the lead.

### Replays

    ./frevo replay results/light/run-000.json                    # the best candidate
    ./frevo replay results/light/run-000.json 5                  # the sixth best
    ./frevo replay results/light/run-000.json --generation 10    # the best as of generation 10
    ./frevo replay results/light/run-000.json --seed 7           # under other random conditions

writes `replay.html`, a self-contained page that plays the recorded
simulation. Replaying champions of early generations next to the final one
shows how the behaviour developed.

## Using an evolved controller elsewhere

A controller that works in the simulation can be taken out as source code:

    ./frevo export results/pole-balancing/run-000.json c
    cc -DCONTROLLER_MAIN controller.c -lm && ./a.out      # its self test

| language | file | meant for |
|---|---|---|
| `c` | `controller.c` | any C or C++ program |
| `arduino` | `controller.ino` | Arduino boards; tables are kept in flash memory on small ones |
| `python` | `controller.py` | scripts, Raspberry Pi, MicroPython |
| `java` | `Controller.java` | Java programs, Android |
| `csharp` | `Controller.cs` | .NET and Unity |
| `javascript` | `controller.js` | web pages and Node.js |
| `c-fixed` | `controller.c` | processors without a floating-point unit: integer arithmetic only |
| `arduino-fixed` | `controller.ino` | the same as a sketch, for boards without a floating-point unit (Uno, Nano, Mega) |

Every file is self-contained and has the same three operations: *reset*
(forget everything), *step* (sensor values in, actions out) and a *self
test*. The header lists what each input and output means in the problem the
controller was evolved for.

**Fixed point.** `c-fixed` and `arduino-fixed` use no floating point at all:
numbers are 32-bit integers holding the value times 65536 (Q16.16, range ±32768,
resolution 0.000015). Inputs are given as `FX(0.5)` (or `(int) (0.5 * 65536)`)
and outputs come back the same way; the logistic function is computed from an
integer `exp`. The self test of such a file is *bit-exact*: it must reproduce
the integers of FREVO's own simulation of the same arithmetic, so anything but
0 means a fault. How far fixed point is from the real controller is a separate
question that the export answers when it writes the file (it prints a note if the
difference is above 0.001; the weights evolved in FREVO stay within ±2 or ±4, far
inside the range). A controller with a weight or product beyond ±32768 is
refused. On an Arduino Uno (simulated) a network takes 12 to 30 % less time than with
`arduino`, for up to 1 kB more program memory
([measurements](benchmark/avr-speed/report.md)); a small network needs one to five
milliseconds per decision either way, so take plain `arduino` unless time is short.

The self test is the answer to "does it still do the same on my
microcontroller?": the file carries a recording of inputs — the first ones the
controller met in its simulation, then some random ones — together with the
outputs it must give, and reports the largest deviation. Run it once on the
target.

What the export cannot know is your hardware. The controller expects its
inputs as the simulation delivered them (see `inputNames()` and the sensor
code of the problem) and returns values between 0 and 1; scaling real sensor
readings to that and the outputs to your actuators is the part to write.

The same options as for `replay` choose another candidate than the best
(`--population predator`, `--generation 40`, a rank). In the workbench, a
stored run has the section *Use this controller outside FREVO* with the code
in every language — and with the exported JavaScript running in the page, so
the controller can be tried with sliders before it leaves:

![Exporting a controller](images/workbench-export.png)

In Unity, add `Controller.cs` to the assets and call it from a component:

    public class Brain : MonoBehaviour {
        readonly Controller controller = new Controller();
        void Start() { Debug.Log("self test: " + controller.SelfTest()); }
        void FixedUpdate() {
            float[] actions = controller.Step(ReadSensors());   // your sensors, scaled as in FREVO
            Apply(actions);                                     // your actuators
        }
    }

## Comparing: sweeps and reports

To compare alternatives, list them with `|`. Every combination is run:

    # experiments/benchmark/double-pole.frevo
    problem               = CartPole
    problem.poles         = 2
    representation        = RecurrentNet | NeatNet
    method                = GA | CellularEA | CMAES | NEAT
    RecurrentNet.hidden   = 3          # a setting of one particular component
    CMAES.population      = 40
    method.generations    = 150
    runs                  = 10

This gives eight variants (`RecurrentNet+GA`, …; pairs that cannot work, such
as CMA-ES with a NeatNet, are skipped with a note), ten runs each, stored in
one sub-directory per variant, and prints a comparison table at the end. Any
value can be swept, also numbers: `method.population = 20 | 50 | 100`.

A setting that only one of the alternatives has is written with the
component's name in front (`RecurrentNet.hidden = 3`); it applies wherever
that component is used.

    ./frevo report results/double-pole

writes `report.md` with the table and two charts into that directory:

* **convergence** — the best fitness over the generations, averaged over the
  runs, with a band of one standard deviation,
* **spread** — the final result of every single run, which shows how reliable
  a variant is.

The table lists for every variant the mean, deviation, median, worst and best
final fitness, how many runs solved the problem (if the problem defines what
"solved" means), how many evaluations that took, and the time per run.
`report` works on any results directory, also for a single experiment with
several runs.

Long batches can be interrupted: `./frevo run … --resume` skips the runs that
are already stored.

**All cores.** Runs and variants are tasks that share the processors: with ten
runs on a 48-thread machine each run gets four threads, with hundreds of runs
one each (`--jobs n` chooses how many run at the same time). A run does not
depend on how many threads it gets, so the numbers are the same on any machine;
only the time differs (the whole benchmark: 25 minutes on 48 threads).

**Noisy problems.** On `Light` and `Fireflies` the fitness of a candidate
depends on the random situations it met, and the best of a generation is partly
the luckiest. `frevo report <dir> --retest 200` tests the final best candidate
of every run again on 200 situations nobody has seen and adds the result to
the table (and, for runs that went on for 50 or more generations, the tested
quality along the way). Compare noisy problems by that column; the plain
*final best* of `Light` is about 0.2 higher than what the controller really
achieves.

## Kinds of problems

**One candidate at a time** (`Xor`, `CartPole`, `Light`, `TMaze`,
`EmergencyExit`, `Fireflies`, `Drones`, `CellPattern`). The simulation returns a score
for a single controller. If there are several agents, they all run copies of
it. Ranking: `Absolute`.

**Games** (`Pong`, `Soccer`). A match only says who was better. The ranking
is a tournament among the population: `SwissTournament` (few games) or
`FullTournament` (everybody against everybody). The reported fitness is the
average score in the tournament of that generation, so it does not have to
rise even when play improves — everybody is getting better at once. Watch
replays, or let champions of different generations play each other.

**Games with roles** (`PredatorPrey`). The sides differ, so there is one
population per role and the `Coevolution` method plays them against each
other. Statistics and champions are kept per role (`prey.best`,
`predator.best`, …); `replay --population predator` chooses the side to look at.
In co-evolution fitness is relative twice over: a rising prey fitness can mean
better prey or worse predators. The replay of `PredatorPrey` therefore draws
the numbers of both species over time; what to look for is whether both
survive and their numbers swing against each other.

## Choosing components

| if the task … | try |
|---|---|
| needs only the current sensor values | `FeedForwardNet` — the smallest search space |
| needs memory (hidden state, velocities to estimate, signals from earlier) | `RecurrentNet`, `SpikingNet`, `MealyMachine` |
| has timing in it, or many interacting agents | `SpikingNet` |
| should yield a controller a person can read, or that runs on tiny hardware | `MealyMachine` |

| if you want … | use |
|---|---|
| quick results on an easy problem | `GA` |
| a network that is no bigger than necessary, or you cannot guess the right size | `NeatNet` with `NEAT` |
| to get past a point where the population keeps converging on a mediocre solution | `NEAT` (species protect alternatives; works with every representation) |
| to fine-tune a fixed network with up to a few hundred weights | `CMAES` with a population of 40 or more |
| to evolve a large network (hundreds to thousands of weights) | `CMAES` with `method.separable = true`; the full matrix version takes minutes per generation from about a thousand weights on. Not always better than `GA` (it is on the double pole, it is not on the cell pattern) |
| steady progress on a noisy problem | `CellularEA` |
| a baseline to see whether evolution does anything | `RandomSearch` |

[BENCHMARK.md](BENCHMARK.md) has the numbers behind this table.

`experiments/memory.frevo` is a good first comparison: it is solved by
networks with memory and cannot be solved without.

## Typical first questions

*How long should it run?* Look at `best` over the generations (`show --csv`).
If it still rises at the end, add generations.

*The best fitness goes down sometimes.* With the `Absolute` ranking the best
candidate is kept and not evaluated again, so `best` never falls. In
tournaments and co-evolution every generation is a new competition, and a
falling number can simply mean stronger opponents.

*Results differ a lot between runs.* That is normal for evolution. Compare
settings over several runs (`runs = 10`), never over one.

*Is the evaluation noisy?* If the problem draws random situations
(`Light`, `Fireflies`, `TMaze`) a candidate can get lucky. These problems say
so, and the `Absolute` ranking then tests survivors again in every generation
(`ranking.reevaluate = true` does that for any other problem you think is
noisy). More `episodes` per evaluation help as well. Judge the result with
`frevo report … --retest 200`: on `Light` the best candidate of a run scores
about 0.2 less on situations it has not seen than the number it was selected
for.
