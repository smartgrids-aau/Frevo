<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/frevo_logo_dark.png">
    <img src="docs/images/frevo_logo.png" alt="FREVO (Framework for Evolutionary Design)" width="241">
  </picture>
</h1>

FREVO evolves controllers, which can be neural networks, state machines, etc. for simulated tasks like  balancing a pole, steering a robot to a light, getting a crowd out of a building, playing soccer as a team.

An experiment is put together from four groups of components:

| part | what it is | examples |
|---|---|---|
| **problem** | the simulation and its score | `CartPole`, `Light`, `Soccer`, `PredatorPrey` |
| **representation** | the kind of controller that is evolved | `FeedForwardNet`, `RecurrentNet`, `SpikingNet`, `NeatNet`, `MealyMachine` |
| **method** | the optimiser | `GA`, `CellularEA`, `NEAT`, `CMAES`, `Coevolution` |
| **ranking** | how candidates are compared | `Absolute`, `SwissTournament` |

Any combination can be run, so a question like "does a spiking network do this
better than a plain neural network?" can be answered for any of the implemented problems.

## Quick start

You need JDK version 17 or newer.

    ./frevo ui

opens the workbench in your browser: choose a problem, press *Run
experiment*, watch.

![The workbench](docs/images/workbench-results.png)

FREVO also supports running experiments via the command line:

    ./frevo run experiments/pole-balancing.frevo     # evolve a pole balancer (a few seconds)
    ./frevo replay results/pole-balancing/run-000.json
    # open replay.html in a browser and watch it
    ./frevo export results/pole-balancing/run-000.json arduino
    # controller.ino: the evolved controller as an Arduino sketch
    # (arduino-fixed and c-fixed: integer arithmetic only, for processors without floating point)

The first call builds FREVO. On Windows use `frevo.bat`. Runs and variants share all
processors; `./frevo report <dir> --retest 200` judges noisy results by unseen conditions.

    ./frevo list                  # what is in the box
    ./frevo info CartPole         # a component and its settings
    ./frevo help                  # all commands

An experiment can be also described in a small text file:

    # experiments/memory.frevo
    problem               = TMaze
    representation        = RecurrentNet
    method.generations    = 150

and everything in it can be overridden on the command line:

    ./frevo run experiments/memory.frevo representation=FeedForwardNet runs=5

## Documentation

* [docs/GUIDE.md](docs/GUIDE.md) - using FREVO: workbench, experiments, results, replays, export
* [docs/COMPONENTS.md](docs/COMPONENTS.md) - every component and every setting
* [docs/EXTENDING.md](docs/EXTENDING.md) - writing your own problem, representation, method or ranking

## Background

FREVO was created at the Alpen-Adria-Universität Klagenfurt (I. Fehérvári,
W. Elmenreich and others) as a tool for the evolutionary design of
self-organising systems. This version is a rewrite of FREVO 1.5 that also
brings in three later works: the export of controllers as source code
(T. Sosnowski, 2017), spiking neural networks (S. Pavlović, 2025) and the
co-evolution of predators and prey (E. Subotić, 2026). Each addition was 
re-implemented on the new core.

For a paper with a general overview on FREVo, please cite:

A. Sobe, I. Fehérvári, and W. Elmenreich. [FREVO: A tool for evolving and evaluating self-organizing systems.](http://mobile.aau.at/publications/sobe-saso12-FREVO_A_Tool_for_Evolving_and_Evaluating_Self-organizing_Systems.pdf) In Proceedings of the 1st International Workshop on Evaluation for Self-Adaptive and Self-Organizing Systems, Lyon, France, September 2012.


Licence: Apache License 2.0, see [LICENSE](LICENSE).
