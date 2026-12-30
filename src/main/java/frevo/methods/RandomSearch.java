package frevo.methods;

import java.util.ArrayList;
import java.util.List;

import frevo.core.Evolution;
import frevo.core.Info;
import frevo.core.Method;
import frevo.core.Param;
import frevo.core.Representation;

@Info("Keeps the best candidates found so far and replaces all others with random new ones. "
        + "Not a serious optimiser: the baseline any real method has to beat.")
public class RandomSearch extends Method {

    @Param(value = "Number of candidates per generation.", min = 2)
    public int population = 50;

    @Param(value = "Number of best candidates kept.", min = 1)
    public int keep = 1;

    @Override
    public void run(Evolution evolution) {
        List<Representation> current = evolution.create(population);
        while (true) {
            evolution.evaluate(current);
            if (!evolution.next(current))
                return;
            List<Representation> next = new ArrayList<>(current.subList(0, Math.min(keep, current.size())));
            while (next.size() < population)
                next.add(evolution.create());
            current = next;
        }
    }
}
