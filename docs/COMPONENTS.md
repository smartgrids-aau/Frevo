# Components

Generated with `./frevo list --markdown`. In an experiment file a setting is written as
`<kind>.<setting> = <value>`, for example `problem.steps = 500`.
*Fine tuning* marks settings whose defaults were measured and are rarely worth changing.

## Problems

### CartPole

A cart on a track balances one or two poles by pushing left or right - the classic control benchmark. BALANCE starts with the pole almost upright; SWING_UP starts with it hanging down. Without velocity sensors the controller needs memory.

| setting | default | meaning |
|---|---|---|
| `task` | `BALANCE` | BALANCE: keep the poles up. SWING_UP: bring a hanging pole up (one pole only). One of BALANCE, SWING_UP. |
| `poles` | `1` | Number of poles on the cart. Two poles of different length are much harder than one. |
| `velocities` | `true` | Whether the controller is told the velocities. Without them it has to work them out itself, which needs memory. |
| `steps` | `1000` | Length of an episode in control steps of 0.02 s. |
| `episodes` | `1` | Episodes per evaluation. The first one uses the standard start, further ones random starts. |
| `force` | `10` | Strongest push in newtons. |

### CellPattern

Identical cells grow a picture by talking to their neighbours. The grid starts blank; each cell only sees its four neighbours through a few signals and decides its own colour. The controller - the same in every cell - has to make the grid arrange itself into a target pattern, like cells forming an organism.

| setting | default | meaning |
|---|---|---|
| `pattern` | `STRIPES` | The picture to grow. One of STRIPES, FRAME, CROSS, DISC, TRICOLOUR. |
| `size` | `12` | Side length of the square grid in cells. |
| `signals` | `2` | Signals a cell shows to its neighbours, besides its colour. |
| `steps` | `24` | Steps the grid has to arrange itself. The picture is judged over the last three. |

### Drones

A team of drones has to fly over as much of an unknown area as possible. No drone knows where it is, where the others are or what has been visited; it only feels what is directly around it: obstacles, the border and, if it has the sensors, other drones. All drones run the same controller. After Fehervari, Elmenreich and Yanmaz, 'Evolving a team of self-organizing UAVs to address spatial coverage problems' (2012).

| setting | default | meaning |
|---|---|---|
| `drones` | `5` | Number of drones. |
| `team` | `FOUR` | What a drone feels of the others. UNSEEN: another drone is indistinguishable from an obstacle; FOUR, EIGHT, WIDE: separate sensors for drones in 4, 8 or 24 cells around. One of UNSEEN, FOUR, EIGHT, WIDE. |
| `size` | `40` | Width and height of the area in cells. |
| `obstacles` | `0.1` | Share of the area covered with obstacles. |
| `steps` | `400` | Length of a flight; every drone moves by one cell per step. |
| `flights` | `5` | Flights per evaluation, each over a new area with new starting points. |
| `pilot` | `EVOLVED` | Lets a simple algorithm fly instead of the evolved controller, to have something to compare with. RANDOM_WALK, RANDOM_DIRECTION (straight on until blocked) or COOPERATIVE (drones that meet part ways). One of EVOLVED, RANDOM_WALK, RANDOM_DIRECTION, COOPERATIVE. |

### EmergencyExit

A crowd has to leave a building through a few exits. Every person runs a copy of the same controller and sees only the direction of the nearest exit and which neighbouring cells are free. Good evacuation emerges from the individuals getting out of each other's way.

| setting | default | meaning |
|---|---|---|
| `layout` | `STADIUM` | The building: a fixed stadium, or random rooms. One of STADIUM, RANDOM. |
| `steps` | `50` | Time to get out, in steps. |
| `size` | `20` | RANDOM layout: side length of the square room in cells. |
| `agents` | `10` | RANDOM layout: number of people. |
| `exits` | `5` | RANDOM layout: number of exits. |
| `obstacles` | `20` | RANDOM layout: number of blocked cells. |
| `episodes` | `10` | RANDOM layout: rooms tried per evaluation. |

### Fireflies

Fireflies learn to flash in unison. Every firefly has an inner clock and flashes when it runs out; seeing neighbours flash - a moment late - its controller may push the clock forward. No firefly sees the whole swarm, yet the swarm should end up flashing together, once per period. A classic of self-organisation.

| setting | default | meaning |
|---|---|---|
| `fireflies` | `12` | Number of fireflies, arranged in a ring. |
| `reach` | `2` | Neighbours a firefly sees on each side. |
| `delay` | `2` | Steps it takes until a flash is seen. Delays are what makes synchronising hard: answering every flash at once sets off endless echoes. |
| `steps` | `1000` | Length of a night in steps; a clock takes 50 steps to run out. |
| `nights` | `3` | Nights per evaluation, each starting with random clocks. |

### Light

A two-wheeled robot with two light sensors has to find and reach a lamp somewhere around it. A simple reactive robotics task: no memory needed, but the robot must learn to search and to steer.

| setting | default | meaning |
|---|---|---|
| `episodes` | `20` | Lamp positions tried per evaluation; the fitness is the average. |
| `steps` | `300` | Longest duration of one episode in steps of 0.1 s. |

### Pong

Team Pong: two teams defend their goal line with several paddles. All paddles of a team run copies of the same controller and must share the work without being told how. A game that can only be scored by letting candidates play each other.

| setting | default | meaning |
|---|---|---|
| `paddles` | `2` | Paddles per team. |
| `steps` | `1500` | Length of a match in steps. |
| `paddleHeight` | `9` | Height of a paddle; the field is 60 high. |
| `paddleSpeed` | `0.9` | Fastest paddle movement per step. |

### PredatorPrey

Predators and prey evolve against each other in a small ecosystem. On a hexagonal grid grass grows, prey graze, predators hunt, both breed and starve. One controller steers all prey, another all predators; they are evolved against each other with a co-evolution method. After the master thesis of Ernest Subotic (2026).

| setting | default | meaning |
|---|---|---|
| `radius` | `14` | Radius of the world in cells. |
| `prey` | `60` | Prey at the start. |
| `predators` | `16` | Predators at the start. |
| `maxPrey` | `200` | Most prey the world holds. |
| `maxPredators` | `60` | Most predators the world holds. |
| `steps` | `500` | Length of a run in steps. A run also ends when a species dies out. |
| `worlds` | `2` | Worlds simulated per game; scores are averaged. |
| `scoring` | `SURVIVAL` | How a species is scored. One of SURVIVAL, HUNGRY_CATCH. |
| `eatReward` | `1` | Bonus per bite of grass (prey) and per catch (predators). |
| `initialEnergy` | `100` | Energy of an animal at the start. |
| `maximumEnergy` | `200` | Most energy an animal can store. |
| `preyDecay` | `1` | Energy a prey loses per step. |
| `predatorDecay` | `2` | Energy a predator loses per step. |
| `catchGain` | `40` | Energy a predator gains from a catch. |
| `biteGain` | `15` | Energy a prey gains from a full bite of grass. |
| `wrap` | `false` | Connect the left and right border of the world. |
| `activeCatch` | `false` | true: a predator must step onto its prey. false: any prey next to a predator is caught. |
| `refuges` | `0` | Share of cells only prey may enter. Above 0 the animals get seven more sensors. |

### Soccer

Robot soccer between two teams of identical players. Each player is a copy of its team's controller and sees only what is nearest: ball, team mate, opponent, the goals. Nobody is assigned a position; team play has to organise itself. The case study FREVO was built around.

| setting | default | meaning |
|---|---|---|
| `players` | `4` | Players per team. |
| `steps` | `600` | Length of a match in steps. |
| `goalReward` | `10` | Points for a goal. Everything else below only matters while goals are rare. |
| `pressureReward` | `2` | Points for keeping the ball in the opponent's half for the whole match. |
| `kickReward` | `0.05` | Points for touching the ball (counted up to ten kicks). |
| `chaseReward` | `0.5` | Points for staying near the ball for the whole match (average over the team). |

### TMaze

A memory test: remember a signal until the end of a corridor. The signal at the start shows whether the reward is left or right; at the junction at its end, many steps later, the agent has to turn the right way. Impossible without memory: a feed-forward network cannot beat chance.

| setting | default | meaning |
|---|---|---|
| `minLength` | `5` | Shortest corridor, in steps between signal and junction. |
| `maxLength` | `15` | Longest corridor. Each run through the maze draws a length between the two. |
| `episodes` | `20` | Runs through the maze per evaluation; half of them with the reward on either side. |
| `noise` | `0.1` | Strength of random flicker on the signal sensors while walking, 0 for none. |

### Xor

The exclusive-or function: the smallest task that needs a hidden neuron. A quick check that evolution works.

## Representations

### FeedForwardNet

Layered neural network without memory: inputs, any number of hidden layers, outputs. Weights and biases are evolved; the structure is fixed.

| setting | default | meaning |
|---|---|---|
| `mutationStrength` | `0.6` | Size of a mutation: how far a changed gene moves, as a share of the genome's own scale (for weights, of their range; 1 is a step as large as the range). One setting for every method. 0.6 was as good or better than 0.3 on all of six problems of a sweep; small mutations (0.1) are clearly worse. |
| `range` | `2` | Initial genes are drawn uniformly from -range..+range; mutations scale with it. |
| `mutationRate` | `1` | Probability of each gene to change in a mutation. |
| `hidden` | `5` | Neurons per hidden layer, separated by commas, e.g. '5' or '8,8'. Empty for no hidden layer. |

### MealyMachine

A finite state machine instead of a neural network. In each state the machine looks at one sensor, compares it with a threshold, and depending on the result picks one of two sets of actions and moves to one of two states. Which sensor, the thresholds, the actions and the wiring are all evolved. Easy to read and to run on the smallest hardware.

| setting | default | meaning |
|---|---|---|
| `mutationStrength` | `0.6` | Size of a mutation: how far a changed gene moves, as a share of the genome's own scale (for weights, of their range; 1 is a step as large as the range). One setting for every method. 0.6 was as good or better than 0.3 on all of six problems of a sweep; small mutations (0.1) are clearly worse. |
| `states` | `6` | Number of states. |
| `tests` | `3` | Sensor tests (state changes) per decision. With one test a decision can depend on a single sensor plus what the machine remembers; more tests let it combine sensors. |
| `mutationRate` | `0.15` | Probability of each part of a state (sensor, threshold, wiring, an action) to change in a mutation. |

### NeatNet

A neural network whose structure is evolved along with its weights (NEAT, Stanley & Miikkulainen 2002). It starts with no hidden neurons - inputs wired straight to outputs - and grows neurons and connections by mutation, so it only becomes as complex as the task demands. Best used with the NEAT method, which protects new structure while it matures.

| setting | default | meaning |
|---|---|---|
| `mutationStrength` | `0.6` | Size of a mutation: how far a changed gene moves, as a share of the genome's own scale (for weights, of their range; 1 is a step as large as the range). One setting for every method. 0.6 was as good or better than 0.3 on all of six problems of a sweep; small mutations (0.1) are clearly worse. |
| `range` | `2` | Initial weights are drawn from -range..+range; weight mutations scale with it. |
| `mutationRate` | `0.8` | Probability of each weight to change in a mutation. |
| `addConnection` | `0.15` | Probability that a mutation adds a connection. |
| `addNeuron` | `0.05` | Probability that a mutation adds a neuron by splitting a connection. |
| `recurrent` | `false` | Allow connections that lead backwards. They give the network memory; without them it is purely reactive. |

### RecurrentNet

Fully connected recurrent neural network, FREVO's 'fully meshed net'. Every hidden and output neuron listens to all neurons including itself, so the network remembers. Weights and biases are evolved.

| setting | default | meaning |
|---|---|---|
| `mutationStrength` | `0.6` | Size of a mutation: how far a changed gene moves, as a share of the genome's own scale (for weights, of their range; 1 is a step as large as the range). One setting for every method. 0.6 was as good or better than 0.3 on all of six problems of a sweep; small mutations (0.1) are clearly worse. |
| `range` | `2` | Initial genes are drawn uniformly from -range..+range; mutations scale with it. |
| `mutationRate` | `1` | Probability of each gene to change in a mutation. |
| `hidden` | `5` | Number of hidden neurons. |
| `iterations` | `2` | How often the network is updated per decision. More updates let a signal travel further through the network. |
| `activation` | `SIGMOID` | How a neuron turns its summed input into its output. One of SIGMOID, LINEAR. |

### SpikingNet

Spiking neural network with one hidden layer of leaky integrate-and-fire neurons. Neurons collect their input in a membrane potential and emit a spike when it crosses a threshold; the output is the recent firing rate. The potentials carry information from one decision to the next. After the master thesis of Stella Pavlovic (2025).

| setting | default | meaning |
|---|---|---|
| `mutationStrength` | `0.6` | Size of a mutation: how far a changed gene moves, as a share of the genome's own scale (for weights, of their range; 1 is a step as large as the range). One setting for every method. 0.6 was as good or better than 0.3 on all of six problems of a sweep; small mutations (0.1) are clearly worse. |
| `range` | `2` | Initial genes are drawn uniformly from -range..+range; mutations scale with it. |
| `mutationRate` | `1` | Probability of each gene to change in a mutation. |
| `hidden` | `5` | Number of hidden neurons. |
| `steps` | `10` | Simulation steps of the network per decision. |
| `beta` | `0.8` | Share of the membrane potential that is kept from one step to the next (the leak). |
| `threshold` | `0.6` | Membrane potential above which a neuron fires. |
| `filterDecay` | `0.8` | Smoothing of the output: share of the previous firing rate kept per step. |
| `recurrent` | `false` | Let hidden neurons also listen to each other's spikes. Adds memory that outlasts the membrane potentials: on the memory task TMaze 16 of 20 runs solve it with, none without. Costs a little on tasks without memory. |

## Methods

### CMAES

Covariance matrix adaptation evolution strategy (Hansen & Ostermeier). Instead of mutating individuals it keeps a bell-shaped cloud of candidates, moves it towards the better ones and learns its shape - which genes should change together, and by how much. The standard method for tuning up to a few hundred numbers; needs a representation with a fixed-length genome. For controllers with more than a few hundred genes the separable variant learns one step size per gene instead of the whole covariance matrix, which costs a little per generation instead of a lot.

| setting | default | meaning |
|---|---|---|
| `generations` | `200` | Number of generations to run. |
| `population` | `50` | Candidates per generation; 0 chooses 4 + 3 ln(genes), the textbook minimum. Larger populations search more broadly; 50 did better than the minimum on six problems. |
| `stepSize` | `1` | Initial step size, as a share of the weight range of the representation. 1 did better than 0.5 or 0.25 on six problems. |
| `separable` | `false` | Separable CMA-ES (Ros and Hansen): learns a step size for every gene but not which genes belong together. Memory and time per generation grow with the number of genes, not with its square; the choice for controllers with hundreds or thousands of genes. The full matrix is slow beyond about 300. |

### CellularEA

Cellular evolutionary algorithm (FREVO's 'CEA2D'). Candidates live on a grid and compete only with their eight neighbours, so good solutions spread slowly and the population stays diverse - slower than the GA on easy problems, more reliable on hard ones.

| setting | default | meaning |
|---|---|---|
| `generations` | `200` | Number of generations to run. |
| `width` | `20` | Width of the grid; the population is width x height. |
| `height` | `5` | Height of the grid. |
| `mutants` | `0.65` | Chance that a beaten candidate is replaced by a mutated copy of the best neighbour. |
| `children` | `0.3` | Chance that a beaten candidate is crossed with the best neighbour instead. In the remaining cases it is replaced by a random newcomer. |
| `mutationScale` | `1.667` | *Fine tuning.* Multiplier on the mutation strength of the representation (1: as set there). The best size of a mutation can differ between methods and depend on the population size. |
| `rateScale` | `1` | *Fine tuning.* Multiplier on the mutation rate of the representation, the share of the genes that change (1: as set there). The best value depends on the size of the network and the strength of the mutations: with strong mutations on a recurrent or spiking network 0.3 was better, on a growing network it was not. |
| `rateAdaptation` | `MEAN` | *Fine tuning.* Adapts the mutation rate while the run goes on, as in the GA: the mutants of a generation are split in three groups at the current rate and 1 +/- rateStep times it, the group with the largest mean gain over the neighbours its members come from gives its rate to the next generation. One of OFF, MEAN. |
| `rateStep` | `0.05` | *Fine tuning.* Relative step of the rate adaptation. |

### Coevolution

Evolves one population per role of a game against each other, for instance predators and prey. A candidate is scored in games against the best of the other populations and against champions of the past. The populations can take turns (as in Ernest Subotic's alternating co-evolution) or all evolve at once.

| setting | default | meaning |
|---|---|---|
| `generations` | `200` | Number of generations to run. |
| `population` | `20` | Candidates per role. |
| `turn` | `20` | Generations one role evolves before the next one takes over; 0 evolves all roles in every generation. |
| `opponents` | `3` | Number of the best opponents every candidate has to face. |
| `veterans` | `1` | Champions of earlier generations added to the opponents (a 'hall of fame'). Facing old strategies as well keeps a population from forgetting how to beat them. |
| `elite` | `0.2` | Share of the best candidates copied unchanged into the next generation. |
| `tournament` | `3` | Candidates drawn for a selection tournament; the best becomes a parent. |
| `crossover` | `0.2` | Chance that a child has two parents instead of one. |
| `mutationScale` | `1` | *Fine tuning.* Multiplier on the mutation strength of the representation (1: as set there). The best size of a mutation can differ between methods and depend on the population size. |
| `rateScale` | `1` | *Fine tuning.* Multiplier on the mutation rate of the representation, the share of the genes that change (1: as set there). The best value depends on the size of the network and the strength of the mutations: with strong mutations on a recurrent or spiking network 0.3 was better, on a growing network it was not. |

### GA

Generational genetic algorithm. The best candidates survive unchanged and are the parents of the next generation: every other place is filled with a mutated copy of one of them, now and then crossed with a second parent first. The mutation rate adapts itself while the run goes on.

| setting | default | meaning |
|---|---|---|
| `generations` | `200` | Number of generations to run. |
| `population` | `100` | Number of candidates. |
| `elite` | `0.2` | Share of the population that survives because it is the best. |
| `crossover` | `0.3` | Chance that an offspring gets a second parent before it is mutated. |
| `mutationScale` | `1.667` | *Fine tuning.* Multiplier on the mutation strength of the representation (1: as set there). The best size of a mutation can differ between methods and depend on the population size. |
| `rateScale` | `1` | *Fine tuning.* Multiplier on the mutation rate of the representation, the share of the genes that change (1: as set there). The best value depends on the size of the network and the strength of the mutations: with strong mutations on a recurrent or spiking network 0.3 was better, on a growing network it was not. |
| `rateAdaptation` | `MEAN` | *Fine tuning.* Adapts the mutation rate (the share of the genes that change) while the run goes on. The offspring of a generation are split in three equal groups that mutate at the current rate, at 1 + rateStep times it and at 1 - rateStep times it (never above the representation's own rate); the group with the largest mean gain over its parents gives its rate to the next generation. The run starts at rateScale. OFF keeps the rate fixed. One of OFF, MEAN. |
| `rateStep` | `0.05` | *Fine tuning.* Relative step of the rate adaptation: 0.05 tries the rate, 5 % more and 5 % less. |

### NEAT

Evolution in species, the method of NEAT. The population is divided into groups of similar candidates that compete mainly among themselves, so a new idea - for instance an added neuron - gets time to be tuned before it has to beat the established solutions. Made for NeatNet, but works with any representation.

| setting | default | meaning |
|---|---|---|
| `generations` | `200` | Number of generations to run. |
| `population` | `150` | Number of candidates. |
| `species` | `10` | Number of species to aim for. The similarity threshold is adjusted to stay near it. |
| `parents` | `0.2` | Share of each species that may have offspring. |
| `crossover` | `0.6` | Chance that a child has two parents instead of one. |
| `patience` | `15` | Generations a species may go without improving before it is given no more offspring. |
| `mutationScale` | `1` | *Fine tuning.* Multiplier on the mutation strength of the representation (1: as set there). The best size of a mutation can differ between methods and depend on the population size. |
| `rateScale` | `1` | *Fine tuning.* Multiplier on the mutation rate of the representation, the share of the genes that change (1: as set there). The best value depends on the size of the network and the strength of the mutations: with strong mutations on a recurrent or spiking network 0.3 was better, on a growing network it was not. |

### RandomSearch

Keeps the best candidates found so far and replaces all others with random new ones. Not a serious optimiser: the baseline any real method has to beat.

| setting | default | meaning |
|---|---|---|
| `generations` | `200` | Number of generations to run. |
| `population` | `50` | Number of candidates per generation. |
| `keep` | `1` | Number of best candidates kept. |

## Rankings

### Absolute

Scores every candidate on its own, in parallel. For problems that return an absolute fitness.

| setting | default | meaning |
|---|---|---|
| `reevaluate` | `false` | Evaluate candidates again that kept their fitness from an earlier generation. Worth it when the problem is noisy and lucky candidates should not survive on one good score; problems that say they are noisy (Light, Fireflies, TMaze, random rooms in EmergencyExit) always do it. |

### FullTournament

Round robin: everybody plays everybody once on each side. The most reliable ranking for two-player games, but the number of games grows with the square of the population.

### SwissTournament

Swiss system: in every round candidates with similar scores so far meet. A handful of rounds gives a usable ranking with far fewer games than a round robin. Works for games with any number of players.

| setting | default | meaning |
|---|---|---|
| `rounds` | `0` | Number of rounds; 0 chooses log2(population) + 1. |
