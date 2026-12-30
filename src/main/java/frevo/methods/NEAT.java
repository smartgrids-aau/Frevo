package frevo.methods;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import frevo.core.Evolution;
import frevo.core.Info;
import frevo.core.Method;
import frevo.core.Param;
import frevo.core.Representation;

@Info("Evolution in species, the method of NEAT. The population is divided into groups of similar candidates that "
        + "compete mainly among themselves, so a new idea - for instance an added neuron - gets time to be tuned "
        + "before it has to beat the established solutions. Made for NeatNet, but works with any representation.")
public class NEAT extends Method {

    @Param(value = "Number of candidates.", min = 10)
    public int population = 150;

    @Param(value = "Number of species to aim for. The similarity threshold is adjusted to stay near it.", min = 1)
    public int species = 10;

    @Param(value = "Share of each species that may have offspring.", min = 0.01, max = 1)
    public double parents = 0.2;

    @Param(value = "Chance that a child has two parents instead of one.", min = 0, max = 1)
    public double crossover = 0.6;

    @Param(value = "Generations a species may go without improving before it is given no more offspring.", min = 1)
    public int patience = 15;

    @Param(value = "Multiplier on the mutation strength of the representation (1: as set there). The best size of a "
            + "mutation can differ between methods and depend on the population size.", min = 0, max = 4, fine = true)
    public double mutationScale = 1;

    @Param(value = "Multiplier on the mutation rate of the representation, the share of the genes that change "
            + "(1: as set there). The best value depends on the size of the network and the strength of the mutations: "
            + "with strong mutations on a recurrent or spiking network 0.3 was better, on a growing network it was not.", min = 0, max = 4, fine = true)
    public double rateScale = 1;

    /** A group of similar candidates. */
    private static final class Species {
        Representation representative; // new members are compared with it
        List<Representation> members = new ArrayList<>(); // best first
        double bestEver = Double.NEGATIVE_INFINITY;
        int lastImproved;
        double share; // of the next generation
    }

    private double threshold = 3.0;

    @Override
    public void run(Evolution evolution) {
        Random random = evolution.random();
        List<Representation> current = evolution.create(population);
        List<Species> all = new ArrayList<>();
        while (true) {
            evolution.evaluate(current);
            if (!evolution.next(current))
                return;
            divide(current, all, evolution.generation(), random);
            allot(all, current, evolution.generation());
            current = breed(all, current.get(0), random);
        }
    }

    /** Assigns every candidate to the first species whose representative is similar enough, or founds a new one. */
    private void divide(List<Representation> ranked, List<Species> all, int generation, Random random) {
        for (Species s : all)
            s.members.clear();
        for (Representation candidate : ranked) { // best first, so every species ends up sorted
            Species home = null;
            for (Species s : all)
                if (candidate.distance(s.representative) < threshold) {
                    home = s;
                    break;
                }
            if (home == null) {
                home = new Species();
                home.representative = candidate;
                home.lastImproved = generation;
                all.add(home);
            }
            home.members.add(candidate);
        }
        all.removeIf(s -> s.members.isEmpty());
        for (Species s : all) {
            s.representative = s.members.get(random.nextInt(s.members.size()));
            if (s.members.get(0).fitness() > s.bestEver) {
                s.bestEver = s.members.get(0).fitness();
                s.lastImproved = generation;
            }
        }
        // Steer the number of species towards the target.
        if (all.size() > species)
            threshold *= 1.1;
        else if (all.size() < species)
            threshold /= 1.1;
    }

    /**
     * Fitness sharing: a species receives offspring in proportion to the
     * average fitness of its members, so a large species cannot take over just
     * by being large. Species that stopped improving get nothing, except the
     * one that holds the best candidate.
     */
    private void allot(List<Species> all, List<Representation> ranked, int generation) {
        double worst = ranked.get(ranked.size() - 1).fitness();
        double total = 0;
        for (Species s : all) {
            double sum = 0;
            for (Representation r : s.members)
                sum += r.fitness() - worst; // shifted, so that negative fitness values work too
            boolean stagnant = generation - s.lastImproved > patience && s.members.get(0) != ranked.get(0);
            s.share = stagnant ? 0 : sum / s.members.size() + 1e-9;
            total += s.share;
        }
        for (Species s : all)
            s.share /= total;
    }

    private List<Representation> breed(List<Species> all, Representation champion, Random random) {
        List<Representation> next = new ArrayList<>(population);
        next.add(champion); // the best candidate is never lost
        for (Species s : all) {
            int offspring = (int) Math.round(s.share * (population - 1));
            if (offspring == 0)
                continue;
            int pool = Math.max(1, (int) Math.ceil(parents * s.members.size()));
            if (s.members.size() >= 5 && s.members.get(0) != champion && offspring > 1) {
                next.add(s.members.get(0)); // the best of a sizeable species survives unchanged
                offspring--;
            }
            for (int i = 0; i < offspring && next.size() < population; i++) {
                Representation mother = s.members.get(random.nextInt(pool));
                Representation child = mother.copy();
                if (pool > 1 && random.nextDouble() < crossover) {
                    Representation father = s.members.get(random.nextInt(pool));
                    if (father != mother)
                        child.crossover(father, random);
                }
                child.mutate(random, mutationScale, rateScale);
                next.add(child);
            }
        }
        while (next.size() < population) { // rounding left a few places: mutants of the champion
            Representation child = champion.copy();
            child.mutate(random, mutationScale, rateScale);
            next.add(child);
        }
        return next;
    }
}
