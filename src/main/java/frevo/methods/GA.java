package frevo.methods;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import frevo.core.Adaptation;
import frevo.core.Evolution;
import frevo.core.Info;
import frevo.core.Method;
import frevo.core.Param;
import frevo.core.Representation;

@Info("Generational genetic algorithm. The best candidates survive unchanged and are the parents of the next "
        + "generation: every other place is filled with a mutated copy of one of them, now and then crossed with a "
        + "second parent first. The mutation rate adapts itself while the run goes on.")
public class GA extends Method {

    @Param(value = "Number of candidates.", min = 4)
    public int population = 100;

    @Param(value = "Share of the population that survives because it is the best.", min = 0, max = 1)
    public double elite = 0.2;

    @Param(value = "Chance that an offspring gets a second parent before it is mutated.", min = 0, max = 1)
    public double crossover = 0.3;

    @Param(value = "Multiplier on the mutation strength of the representation (1: as set there). The best size of a "
            + "mutation can differ between methods and depend on the population size.", min = 0, max = 4, fine = true)
    public double mutationScale = 5.0 / 3; // a strength of exactly 1.0 on the representation's 0.6

    @Param(value = "Multiplier on the mutation rate of the representation, the share of the genes that change "
            + "(1: as set there). The best value depends on the size of the network and the strength of the mutations: "
            + "with strong mutations on a recurrent or spiking network 0.3 was better, on a growing network it was not.", min = 0, max = 4, fine = true)
    public double rateScale = 1;

    @Param(value = "Adapts the mutation rate (the share of the genes that change) while the run goes on. The offspring of a "
            + "generation are split in three equal groups that mutate at the current rate, at 1 + rateStep times it "
            + "and at 1 - rateStep times it (never above the representation's own rate); the group with the "
            + "largest mean gain over its parents gives its rate to the next generation. The run starts at rateScale. "
            + "OFF keeps the rate fixed.", fine = true)
    public Adaptation rateAdaptation = Adaptation.MEAN;

    @Param(value = "Relative step of the rate adaptation: 0.05 tries the rate, 5 % more and 5 % less.", min = 0.001, max = 0.5, fine = true)
    public double rateStep = 0.05;

    @Override
    public void run(Evolution evolution) {
        List<Representation> current = evolution.create(population);
        Adapter rate = new Adapter(rateAdaptation, rateScale, rateStep);
        while (true) {
            evolution.evaluate(current);
            rate.adapt(current, evolution);
            if (!evolution.next(current))
                return;
            current = breed(current, rate, evolution);
        }
    }

    private List<Representation> breed(List<Representation> ranked, Adapter rate, Evolution evolution) {
        Random random = evolution.random();
        int size = ranked.size();
        List<Representation> parents = ranked.subList(0, Math.max(1, Math.min(size, (int) Math.round(elite * size))));
        List<Representation> next = new ArrayList<>(parents);
        while (next.size() < size) {
            Representation parent = parents.get(random.nextInt(parents.size()));
            Representation child = parent.copy();
            if (parents.size() > 1 && random.nextDouble() < crossover) {
                Representation second = parents.get(random.nextInt(parents.size()));
                if (second.distance(child) > 0)
                    child.crossover(second, random);
            }
            child.mutate(random, mutationScale, rate.rateFor(child, parent));
            next.add(child);
        }
        return next;
    }
}
