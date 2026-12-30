package frevo.problems;

import java.util.Random;

import frevo.core.Controller;
import frevo.core.GameProblem;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Trial;
import frevo.problems.predatorprey.HexWorld;

@Info("Predators and prey evolve against each other in a small ecosystem. On a hexagonal grid grass grows, prey graze, predators hunt, both breed and starve. "
        + "One controller steers all prey, another all predators; they are evolved against each other "
        + "with a co-evolution method. After the master thesis of Ernest Subotic (2026).")
public class PredatorPrey extends GameProblem {

    public enum Scoring {
        /** A species scores the steps its members stayed alive. */
        SURVIVAL,
        /** Prey score alive-steps; predators score catches, more the hungrier they were (the thesis' first scoring). */
        HUNGRY_CATCH
    }

    @Param(value = "Radius of the world in cells.", min = 2)
    public int radius = 14;
    @Param(value = "Prey at the start.", min = 1)
    public int prey = 60;
    @Param(value = "Predators at the start.", min = 1)
    public int predators = 16;
    @Param(value = "Most prey the world holds.", min = 1)
    public int maxPrey = 200;
    @Param(value = "Most predators the world holds.", min = 1)
    public int maxPredators = 60;
    @Param(value = "Length of a run in steps. A run also ends when a species dies out.", min = 1)
    public int steps = 500;
    @Param(value = "Worlds simulated per game; scores are averaged.", min = 1)
    public int worlds = 2;
    @Param("How a species is scored.")
    public Scoring scoring = Scoring.SURVIVAL;
    @Param(value = "Bonus per bite of grass (prey) and per catch (predators).", min = 0)
    public double eatReward = 1;
    @Param(value = "Energy of an animal at the start.", min = 1)
    public double initialEnergy = 100;
    @Param(value = "Most energy an animal can store.", min = 1)
    public double maximumEnergy = 200;
    @Param(value = "Energy a prey loses per step.", min = 0)
    public double preyDecay = 1;
    @Param(value = "Energy a predator loses per step.", min = 0)
    public double predatorDecay = 2;
    @Param(value = "Energy a predator gains from a catch.", min = 0)
    public double catchGain = 40;
    @Param(value = "Energy a prey gains from a full bite of grass.", min = 0)
    public double biteGain = 15;
    @Param("Connect the left and right border of the world.")
    public boolean wrap = false;
    @Param("true: a predator must step onto its prey. false: any prey next to a predator is caught.")
    public boolean activeCatch = false;
    @Param(value = "Share of cells only prey may enter. Above 0 the animals get seven more sensors.", min = 0, max = 1)
    public double refuges = 0;

    private HexWorld.Settings settings() {
        HexWorld.Settings s = new HexWorld.Settings();
        s.gridRadius = radius;
        s.prey = prey;
        s.predators = predators;
        s.maxPrey = maxPrey;
        s.maxPredators = maxPredators;
        s.maximumSteps = steps;
        s.initialEnergy = initialEnergy;
        s.maximumEnergy = maximumEnergy;
        s.energyDecayPrey = preyDecay;
        s.energyDecayPredator = predatorDecay;
        s.energyGainCatch = catchGain;
        s.foodEnergyGain = biteGain;
        s.wrapHorizontal = wrap;
        s.activeCatch = activeCatch;
        s.refugeFraction = refuges;
        return s;
    }

    @Override
    public int inputs() {
        return HexWorld.sensorCount(settings());
    }

    @Override
    public int outputs() {
        return HexWorld.OUTPUTS;
    }

    @Override
    public String[] roles() {
        return new String[] { "prey", "predator" };
    }

    @Override
    public String[] inputNames() {
        String[] names = new String[inputs()];
        names[0] = "own column";
        names[1] = "own row";
        names[2] = "own energy";
        names[3] = "grass here";
        String[] directions = { "east", "north-east", "north-west", "west", "south-west", "south-east" };
        for (int d = 0; d < 6; d++) {
            names[4 + 2 * d] = "prey " + directions[d];
            names[5 + 2 * d] = "predator " + directions[d];
        }
        if (names.length > 16) {
            names[16] = "in a refuge";
            for (int d = 0; d < 6; d++)
                names[17 + d] = "refuge " + directions[d];
        }
        return names;
    }

    @Override
    public String[] outputNames() {
        return new String[] { "go east", "go north-east", "go north-west", "go west", "go south-west",
                "go south-east", "eat (prey only)" };
    }

    /** The numbers of prey (white) and predators (red) over time, as two lines below the world. */
    private void drawCensus(frevo.core.Scene scene, java.util.List<int[]> census, double x, double y, double width,
            double height) {
        scene.color("#1f2937").rect(x, y, width, height);
        for (int species = 0; species < 2; species++) {
            scene.color(species == 0 ? "#f5f5f0" : "#e14637");
            double scale = species == 0 ? maxPrey : maxPredators;
            for (int t = 1; t < census.size(); t++)
                scene.line(x + width * (t - 1) / steps, y + height * (1 - census.get(t - 1)[species] / scale), x + width
                        * t / steps, y + height * (1 - census.get(t)[species] / scale), 0.18);
        }
    }

    @Override
    public double[] play(Controller[] players, Trial trial) {
        double preyScore = 0, predatorScore = 0;
        for (int w = 0; w < worlds; w++) {
            HexWorld world = new HexWorld(settings(), players[1], players[0], new Random(trial.random.nextLong()));
            double reach = Math.sqrt(3) * (radius + 1), bottom = 1.5 * radius + 1.5;
            java.util.List<int[]> census = new java.util.ArrayList<>();
            while (world.isRunning()) {
                world.step();
                if (trial.recording()) {
                    census.add(new int[] { HexWorld.living(world.prey), HexWorld.living(world.predators) });
                    var scene = trial.frame(-reach, -bottom, reach, bottom + 0.45 * bottom);
                    world.draw(scene);
                    drawCensus(scene, census, -reach, bottom + 0.05 * bottom, 2 * reach, 0.38 * bottom);
                    scene.caption(String.format("world %d   step %d   prey %d   predators %d   catches %d", w + 1,
                            world.step, HexWorld.living(world.prey), HexWorld.living(world.predators), world.catches));
                }
            }
            boolean survival = scoring == Scoring.SURVIVAL;
            preyScore += (survival ? world.survivalScore(HexWorld.Role.PREY) : world.preyAliveSteps) + eatReward
                    * world.bites;
            predatorScore += survival ? world.survivalScore(HexWorld.Role.PREDATOR) + eatReward * world.catches
                    : world.hungryCatchScore;
            trial.note("steps of world " + (w + 1), world.step);
            trial.note("fewest prey in world " + (w + 1), world.minimumPrey);
            trial.note("fewest predators in world " + (w + 1), world.minimumPredators);
        }
        trial.framesPerSecond(12);
        return new double[] { preyScore / worlds, predatorScore / worlds };
    }
}
