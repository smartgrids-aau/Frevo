package study;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;

import frevo.core.Evolution;
import frevo.core.Info;
import frevo.core.Method;
import frevo.core.Param;
import frevo.core.Problem;
import frevo.core.Representation;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("Novelty search (Lehman and Stanley): selects for being different, not for being good. Every candidate is "
        + "described by what it did (the problem's 'behaviour', for instance where a robot ended up) and parents are "
        + "the ones whose behaviour is furthest from everything seen before. Finds ways around traps that closeness to "
        + "the goal puts in the path of ordinary search. The problem has to describe behaviour.")
public class NoveltySearch extends Method {

    @Param(value = "Number of candidates.", min = 4)
    public int population = 50;

    @Param(value = "Share of the population that becomes parents: the most novel ones.", min = 0.02, max = 1)
    public double parents = 0.2;

    @Param(value = "Neighbours whose distance defines novelty.", min = 1)
    public int neighbours = 10;

    @Param(value = "Candidates added to the archive of past behaviours per generation (the most novel ones).", min = 0)
    public int archiveRate = 3;

    @Param(value = "How much the score of a candidate is its fitness instead of its novelty, 0..1. 0 is pure novelty "
            + "search, 1 ordinary search.", min = 0, max = 1)
    public double fitnessWeight = 0;

    @Override
    public String unsupported(Problem problem, Representation representation) {
        String reason = super.unsupported(problem, representation);
        if (reason == null && !(problem instanceof SingleProblem))
            reason = "it needs a problem that scores one candidate on its own";
        return reason;
    }

    @Param(value = "Multiplier on the mutation strength of the representation.", min = 0, max = 4)
    public double mutationScale = 1;

    @Override
    public void run(Evolution evolution) {
        Random random = evolution.random();
        List<double[]> archive = new ArrayList<>();
        List<Representation> current = evolution.create(population);
        Representation bestEver = null;
        while (true) {
            double[][] behaviour = evaluate(current, evolution);
            // Parents are chosen on a score made of novelty (and, if asked for, fitness); the statistics and the
            // champions of the run are about the problem's own fitness.
            double[] novelty = novelty(behaviour, archive);
            double[] score = new double[current.size()];
            double[] noveltyRank = rank(novelty), fitnessRank = new double[current.size()];
            double[] fitness = new double[current.size()];
            for (int i = 0; i < fitness.length; i++)
                fitness[i] = current.get(i).fitness();
            fitnessRank = rank(fitness);
            for (int i = 0; i < score.length; i++)
                score[i] = (1 - fitnessWeight) * noveltyRank[i] + fitnessWeight * fitnessRank[i];
            Integer[] byScore = new Integer[score.length];
            for (int i = 0; i < byScore.length; i++)
                byScore[i] = i;
            Arrays.sort(byScore, (a, b) -> Double.compare(score[b], score[a]));
            List<Representation> breeders = new ArrayList<>();
            int count = Math.max(1, (int) Math.round(parents * current.size()));
            for (int i = 0; i < count; i++)
                breeders.add(current.get(byScore[i]));

            for (int i = 0; i < Math.min(archiveRate, byScore.length); i++)
                archive.add(behaviour[byScore[i]]);

            // The best candidate so far stays visible even though selection does not look at fitness.
            Representation best = current.stream().max(java.util.Comparator.comparingDouble(Representation::fitness))
                    .get();
            if (bestEver == null || best.fitness() > bestEver.fitness())
                bestEver = best.copy();
            List<Representation> reported = new ArrayList<>(current);
            if (!reported.contains(bestEver) && bestEver.fitness() > best.fitness())
                reported.set(reported.size() - 1, bestEver);
            Evolution.sort(reported);
            if (!evolution.next(reported))
                return;

            List<Representation> next = new ArrayList<>(breeders);
            while (next.size() < population) {
                Representation child = breeders.get(random.nextInt(breeders.size())).copy();
                child.mutate(random, mutationScale);
                next.add(child);
            }
            current = next;
        }
    }

    /** Scores every candidate that has no fitness yet and returns the behaviour of all of them. */
    private double[][] evaluate(List<Representation> candidates, Evolution evolution) {
        List<Callable<double[]>> tasks = new ArrayList<>();
        for (Representation r : candidates) {
            tasks.add(() -> {
                Trial trial = evolution.trial(0);
                double fitness = ((SingleProblem) evolution.newProblem()).evaluate(r.copy(), trial);
                double[] behaviour = trial.behavior();
                if (behaviour == null)
                    throw new IllegalStateException(evolution.problem().getClass().getSimpleName()
                            + " does not describe behaviour (Trial.behavior); novelty search needs that");
                double[] both = Arrays.copyOf(behaviour, behaviour.length + 1);
                both[behaviour.length] = fitness;
                return both;
            });
        }
        List<double[]> results = evolution.parallel(tasks);
        double[][] behaviour = new double[candidates.size()][];
        for (int i = 0; i < behaviour.length; i++) {
            double[] both = results.get(i);
            candidates.get(i).setFitness(both[both.length - 1]);
            behaviour[i] = Arrays.copyOf(both, both.length - 1);
        }
        evolution.countEvaluations(candidates.size());
        return behaviour;
    }

    /** Mean distance of each behaviour to its nearest neighbours among the others and the archive. */
    private double[] novelty(double[][] behaviour, List<double[]> archive) {
        double[] novelty = new double[behaviour.length];
        for (int i = 0; i < behaviour.length; i++) {
            double[] distances = new double[behaviour.length - 1 + archive.size()];
            int k = 0;
            for (int j = 0; j < behaviour.length; j++)
                if (j != i)
                    distances[k++] = distance(behaviour[i], behaviour[j]);
            for (double[] old : archive)
                distances[k++] = distance(behaviour[i], old);
            Arrays.sort(distances);
            int n = Math.min(neighbours, distances.length);
            double sum = 0;
            for (int d = 0; d < n; d++)
                sum += distances[d];
            novelty[i] = n == 0 ? 0 : sum / n;
        }
        return novelty;
    }

    private static double distance(double[] a, double[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++)
            sum += (a[i] - b[i]) * (a[i] - b[i]);
        return Math.sqrt(sum);
    }

    /** Position of each value in the sorted order, scaled to 0..1 (1 for the largest). */
    private static double[] rank(double[] values) {
        Integer[] order = new Integer[values.length];
        for (int i = 0; i < order.length; i++)
            order[i] = i;
        Arrays.sort(order, (a, b) -> Double.compare(values[a], values[b]));
        double[] rank = new double[values.length];
        for (int i = 0; i < order.length; i++)
            rank[order[i]] = order.length == 1 ? 1 : i / (double) (order.length - 1);
        return rank;
    }
}
