package study;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import frevo.core.Evolution;
import frevo.core.Info;
import frevo.core.Method;
import frevo.core.Param;
import frevo.core.Representation;

@Info("The old FREVO genetic algorithm (NNGA). The best candidates and a few lucky ones survive; "
        + "the rest of the next generation are mutated survivors, children of two survivors, and newcomers.")
public class ClassicGA extends Method {

    @Param(value = "Number of candidates.", min = 4)
    public int population = 50;

    @Param(value = "Share of the population that survives because it is the best.", min = 0, max = 1)
    public double elite = 0.15;

    @Param(value = "Share that survives although it is not among the best, chosen for being different.", min = 0, max = 1)
    public double lucky = 0.10;

    @Param(value = "Share created by mutating a survivor.", min = 0, max = 1)
    public double mutants = 0.40;

    @Param(value = "Share created by crossing two survivors. Whatever is left after all shares is filled with random newcomers.", min = 0, max = 1)
    public double children = 0.30;

    @Param(value = "Multiplier on the mutation strength of the representation.", min = 0, max = 4)
    public double mutationScale = 1;

    @Override
    public void run(Evolution evolution) {
        List<Representation> current = evolution.create(population);
        while (true) {
            evolution.evaluate(current);
            if (!evolution.next(current))
                return;
            current = breed(current, evolution);
        }
    }

    private List<Representation> breed(List<Representation> ranked, Evolution evolution) {
        Random random = evolution.random();
        int size = ranked.size();
        int eliteCount = Math.max(1, (int) Math.round(elite * size));
        int luckyCount = (int) Math.round(lucky * size);
        int mutantCount = (int) Math.round(mutants * size);
        int childCount = (int) Math.round(children * size);

        List<Representation> next = new ArrayList<>(ranked.subList(0, Math.min(eliteCount, size)));

        // Lucky survivors: of two random non-elite candidates, the one that
        // differs more from the best keeps diversity in the gene pool.
        List<Representation> rest = new ArrayList<>(ranked.subList(next.size(), size));
        for (int i = 0; i < luckyCount && !rest.isEmpty(); i++) {
            Representation a = rest.get(random.nextInt(rest.size()));
            Representation b = rest.get(random.nextInt(rest.size()));
            Representation pick = a.distance(ranked.get(0)) >= b.distance(ranked.get(0)) ? a : b;
            rest.remove(pick);
            next.add(pick);
        }
        List<Representation> survivors = List.copyOf(next);

        for (int i = 0; i < mutantCount && next.size() < size; i++) {
            Representation mutant = survivors.get(random.nextInt(survivors.size())).copy();
            mutant.mutate(random, mutationScale);
            next.add(mutant);
        }
        for (int i = 0; i < childCount && next.size() < size && survivors.size() > 1; i++) {
            Representation mother = survivors.get(random.nextInt(survivors.size()));
            // The father is the most different of a few random survivors.
            Representation father = null;
            for (int tries = 0; tries < 5; tries++) {
                Representation candidate = survivors.get(random.nextInt(survivors.size()));
                if (candidate != mother && (father == null || mother.distance(candidate) > mother.distance(father)))
                    father = candidate;
            }
            Representation child = mother.copy();
            if (father != null)
                child.crossover(father, random);
            else
                child.mutate(random, mutationScale);
            next.add(child);
        }
        while (next.size() < size)
            next.add(evolution.create());
        return next;
    }
}
