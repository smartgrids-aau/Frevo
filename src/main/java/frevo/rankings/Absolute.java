package frevo.rankings;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import frevo.core.Evolution;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Problem;
import frevo.core.Ranking;
import frevo.core.Representation;
import frevo.core.SingleProblem;

@Info("Scores every candidate on its own, in parallel. For problems that return an absolute fitness.")
public class Absolute extends Ranking {

    @Param("Evaluate candidates again that kept their fitness from an earlier generation. "
            + "Worth it when the problem is noisy and lucky candidates should not survive on one good score; "
            + "problems that say they are noisy (Light, Fireflies, TMaze, random rooms in EmergencyExit) always do it.")
    public boolean reevaluate = false;

    @Override
    public void rank(List<Representation> candidates, Evolution evolution) {
        List<Representation> todo = new ArrayList<>();
        for (Representation r : candidates)
            if (reevaluate || evolution.problem().noisy() || !r.isEvaluated())
                todo.add(r);
        List<Callable<Double>> tasks = new ArrayList<>();
        for (Representation r : todo) {
            // Same salt for everyone: all candidates of a generation face the same conditions.
            tasks.add(() -> ((SingleProblem) evolution.newProblem()).evaluate(r.copy(), evolution.trial(0)));
        }
        List<Double> fitness = evolution.parallel(tasks);
        for (int i = 0; i < todo.size(); i++)
            todo.get(i).setFitness(fitness.get(i));
        evolution.countEvaluations(todo.size());
    }

    @Override
    public String unsupported(Problem problem) {
        return problem instanceof SingleProblem ? null
                : problem.getClass().getSimpleName() + " is a game, which needs a tournament ranking";
    }
}
