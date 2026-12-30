package frevo.methods;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;

import frevo.core.Controller;
import frevo.core.Evolution;
import frevo.core.GameProblem;
import frevo.core.Info;
import frevo.core.Method;
import frevo.core.Param;
import frevo.core.Problem;
import frevo.core.Representation;

@Info("Evolves one population per role of a game against each other, for instance predators and prey. "
        + "A candidate is scored in games against the best of the other populations and against champions of the past. "
        + "The populations can take turns (as in Ernest Subotic's alternating co-evolution) or all evolve at once.")
public class Coevolution extends Method {

    @Param(value = "Candidates per role.", min = 4)
    public int population = 20;

    @Param(value = "Generations one role evolves before the next one takes over; 0 evolves all roles in every generation.", min = 0)
    public int turn = 20;

    @Param(value = "Number of the best opponents every candidate has to face.", min = 1)
    public int opponents = 3;

    @Param(value = "Champions of earlier generations added to the opponents (a 'hall of fame'). Facing old strategies "
            + "as well keeps a population from forgetting how to beat them.", min = 0)
    public int veterans = 1;

    @Param(value = "Share of the best candidates copied unchanged into the next generation.", min = 0, max = 1)
    public double elite = 0.2;

    @Param(value = "Candidates drawn for a selection tournament; the best becomes a parent.", min = 1)
    public int tournament = 3;

    @Param(value = "Chance that a child has two parents instead of one.", min = 0, max = 1)
    public double crossover = 0.2;

    @Param(value = "Multiplier on the mutation strength of the representation (1: as set there). The best size of a "
            + "mutation can differ between methods and depend on the population size.", min = 0, max = 4, fine = true)
    public double mutationScale = 1;

    @Param(value = "Multiplier on the mutation rate of the representation, the share of the genes that change "
            + "(1: as set there). The best value depends on the size of the network and the strength of the mutations: "
            + "with strong mutations on a recurrent or spiking network 0.3 was better, on a growing network it was not.", min = 0, max = 4, fine = true)
    public double rateScale = 1;

    @Override
    public String unsupported(Problem problem, Representation representation) {
        return problem instanceof GameProblem game && game.roles() != null ? null
                : "Coevolution needs a game with different roles, and " + problem.getClass().getSimpleName() + " has none";
    }

    @Override
    public void run(Evolution evolution) {
        String[] roles = ((GameProblem) evolution.problem()).roles();
        Map<String, List<Representation>> populations = new LinkedHashMap<>();
        for (String role : roles)
            populations.put(role, evolution.create(population));

        while (true) {
            int active = turn == 0 ? -1 : (evolution.generation() / turn) % roles.length;
            for (int r = 0; r < roles.length; r++) {
                if (active >= 0 && r != active)
                    continue;
                List<Representation> candidates = populations.get(roles[r]);
                if (candidates.get(0).isEvaluated())
                    populations.put(roles[r], candidates = breed(candidates, evolution.random()));
                score(candidates, r, roles, populations, evolution);
                Evolution.sort(candidates);
            }
            if (!evolution.next(populations))
                return;
        }
    }

    /** Plays every candidate of one role against the best candidates of the other roles. */
    private void score(List<Representation> candidates, int role, String[] roles,
            Map<String, List<Representation>> populations, Evolution evolution) {
        // Line-ups of the other roles: the current best, then champions of the past drawn at random.
        List<Representation[]> lineUps = new ArrayList<>();
        for (int o = 0; o < opponents + veterans; o++) {
            Representation[] lineUp = new Representation[roles.length];
            for (int r = 0; r < roles.length; r++) {
                List<Representation> others = populations.get(roles[r]);
                lineUp[r] = others.get(o % others.size());
                if (o >= opponents) {
                    String name = roles[r];
                    List<Evolution.Champion> past = evolution.champions().stream()
                            .filter(c -> c.population().equals(name)).toList();
                    if (!past.isEmpty())
                        lineUp[r] = past.get(evolution.random().nextInt(past.size())).candidate();
                }
            }
            lineUps.add(lineUp);
        }
        List<Callable<Double>> games = new ArrayList<>();
        for (Representation candidate : candidates) {
            for (int o = 0; o < lineUps.size(); o++) {
                Representation[] lineUp = lineUps.get(o);
                long salt = o;
                games.add(() -> {
                    Controller[] players = new Controller[roles.length];
                    for (int r = 0; r < roles.length; r++)
                        players[r] = (r == role ? candidate : lineUp[r]).copy();
                    // The same salt for all candidates: everybody meets line-up o in the same world.
                    return ((GameProblem) evolution.newProblem()).play(players, evolution.trial(salt))[role];
                });
            }
        }
        List<Double> scores = evolution.parallel(games);
        int perCandidate = lineUps.size();
        for (int c = 0; c < candidates.size(); c++) {
            double sum = 0;
            for (int o = 0; o < perCandidate; o++)
                sum += scores.get(c * perCandidate + o);
            candidates.get(c).setFitness(sum / perCandidate);
        }
        evolution.countEvaluations(games.size());
    }

    /** The elite survives; the rest are mutated (and sometimes crossed) winners of selection tournaments. */
    private List<Representation> breed(List<Representation> ranked, Random random) {
        int keep = Math.max(1, (int) Math.round(elite * ranked.size()));
        List<Representation> next = new ArrayList<>();
        for (int i = 0; i < keep; i++)
            next.add(ranked.get(i).copy());
        while (next.size() < ranked.size()) {
            Representation child = select(ranked, random).copy();
            if (random.nextDouble() < crossover)
                child.crossover(select(ranked, random), random);
            child.mutate(random, mutationScale, rateScale);
            next.add(child);
        }
        return next;
    }

    private Representation select(List<Representation> ranked, Random random) {
        Representation best = ranked.get(random.nextInt(ranked.size()));
        for (int i = 1; i < tournament; i++) {
            Representation rival = ranked.get(random.nextInt(ranked.size()));
            if (rival.fitness() > best.fitness())
                best = rival;
        }
        return best;
    }
}
