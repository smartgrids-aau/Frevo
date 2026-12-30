package frevo.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import frevo.core.Components;
import frevo.core.Components.Description;
import frevo.core.Components.Kind;
import frevo.core.Components.Parameter;

/** The catalogue as a document, and starting points for new components. */
final class Catalogue {

    private Catalogue() {
    }

    /** All components with their settings as Markdown (docs/COMPONENTS.md is generated from this). */
    static String markdown() {
        StringBuilder out = new StringBuilder("# Components\n\n"
                + "Generated with `./frevo list --markdown`. In an experiment file a setting is written as\n"
                + "`<kind>.<setting> = <value>`, for example `problem.steps = 500`.\n"
                + "*Fine tuning* marks settings whose defaults were measured and are rarely worth changing.\n");
        for (Kind kind : Kind.values()) {
            out.append("\n## ").append(Character.toUpperCase(kind.key().charAt(0))).append(kind.key().substring(1))
                    .append("s\n");
            for (Description d : Components.all(kind)) {
                out.append("\n### ").append(d.name()).append("\n\n").append(d.doc()).append("\n");
                if (d.parameters().isEmpty())
                    continue;
                out.append("\n| setting | default | meaning |\n|---|---|---|\n");
                List<Parameter> ordered = new ArrayList<>(d.parameters());
                ordered.sort(Comparator.comparing(Parameter::fine)); // the important ones first
                for (Parameter p : ordered) {
                    String choices = p.choices().isEmpty() ? "" : " One of " + String.join(", ", p.choices()) + ".";
                    out.append("| `").append(p.name()).append("` | ").append(p.defaultValue().isEmpty() ? "(empty)"
                            : "`" + p.shownDefault() + "`").append(" | ").append(p.fine() ? "*Fine tuning.* " : "").append(p.doc().replace("|", "\\|"))
                            .append(choices).append(" |\n");
                }
            }
        }
        return out.toString();
    }

    private static final String PROBLEM = """
            package frevo.problems;

            import frevo.core.Controller;
            import frevo.core.Info;
            import frevo.core.Param;
            import frevo.core.SingleProblem;
            import frevo.core.Trial;

            @Info("TODO: say in a sentence or two what has to be achieved.")
            public class NAME extends SingleProblem {

                @Param(value = "Length of an episode in steps.", min = 1)
                public int steps = 100;

                @Override
                public int inputs() {
                    return 1; // TODO: number of sensor values the controller receives
                }

                @Override
                public int outputs() {
                    return 1; // TODO: number of action values it returns
                }

                /** The start is random, so a good score can be luck. Without randomness: delete this method. */
                @Override
                public boolean noisy() {
                    return true;
                }

                @Override
                public double evaluate(Controller controller, Trial trial) {
                    double fitness = 0;
                    double position = trial.random.nextDouble(); // all randomness comes from the trial
                    for (int step = 0; step < steps; step++) {
                        double[] action = controller.step(new double[] { position }); // each action is within 0..1
                        position += (action[0] - 0.5) * 0.1;
                        fitness -= Math.abs(position - 0.5); // TODO: your simulation and your score; higher is better

                        // Optional: draw the situation for replays. Costs nothing while evolving.
                        trial.frame(0, 0, 1, 0.2).color("#2563eb").circle(position, 0.1, 0.03).caption("step " + step);
                    }
                    return fitness / steps;
                }
            }
            """;

    private static final String REPRESENTATION = """
            package frevo.representations;

            import frevo.core.Info;
            import frevo.core.Param;
            import frevo.core.VectorRepresentation;

            @Info("TODO: say in a sentence or two what kind of controller this is.")
            public class NAME extends VectorRepresentation {

                @Param(value = "TODO: a setting of your controller.", min = 1)
                public int size = 4;

                /** How many numbers evolution has to find. inputs() and outputs() are known here. */
                @Override
                protected int geneCount() {
                    return outputs() * (inputs() + 1);
                }

                /** Turns sensor values into actions (each within 0..1) using the genes. */
                @Override
                public double[] step(double[] inputs) {
                    double[] out = new double[outputs()];
                    int g = 0;
                    for (int o = 0; o < out.length; o++) {
                        double sum = genes[g++];
                        for (double in : inputs)
                            sum += genes[g++] * in;
                        out[o] = sigmoid(sum);
                    }
                    return out;
                }

                /** Forget everything remembered between steps (nothing, in this example). */
                @Override
                public void reset() {
                }
            }
            """;

    private static final String METHOD = """
            package frevo.methods;

            import java.util.ArrayList;
            import java.util.List;

            import frevo.core.Evolution;
            import frevo.core.Info;
            import frevo.core.Method;
            import frevo.core.Param;
            import frevo.core.Representation;

            @Info("TODO: say in a sentence or two how this method searches.")
            public class NAME extends Method {

                @Param(value = "Number of candidates.", min = 2)
                public int population = 20;

                @Override
                public void run(Evolution evolution) {
                    List<Representation> current = evolution.create(population);
                    while (true) {
                        evolution.evaluate(current); // assigns fitness and sorts, best first
                        if (!evolution.next(current)) // statistics, stop conditions
                            return;
                        // TODO: your way of making the next generation. Here: mutated copies of the better half.
                        List<Representation> next = new ArrayList<>(current.subList(0, population / 2));
                        while (next.size() < population) {
                            Representation child = current.get(evolution.random().nextInt(population / 2)).copy();
                            child.mutate(evolution.random());
                            next.add(child);
                        }
                        current = next;
                    }
                }
            }
            """;

    private static final String RANKING = """
            package frevo.rankings;

            import java.util.List;

            import frevo.core.Evolution;
            import frevo.core.Info;
            import frevo.core.Problem;
            import frevo.core.Ranking;
            import frevo.core.Representation;
            import frevo.core.SingleProblem;

            @Info("TODO: say in a sentence or two how candidates are compared.")
            public class NAME extends Ranking {

                @Override
                public void rank(List<Representation> candidates, Evolution evolution) {
                    for (Representation candidate : candidates) { // TODO: evolution.parallel(...) runs tasks on all cores
                        SingleProblem problem = (SingleProblem) evolution.newProblem();
                        candidate.setFitness(problem.evaluate(candidate.copy(), evolution.trial(0)));
                    }
                    evolution.countEvaluations(candidates.size());
                }

                @Override
                public String unsupported(Problem problem) {
                    return problem instanceof SingleProblem ? null : "NAME scores candidates one by one, which a game cannot do";
                }
            }
            """;

    /** Writes the source file of a new component with the parts to fill in marked TODO. */
    static void scaffold(List<String> args) throws IOException {
        if (args.size() != 2)
            throw new IllegalArgumentException("usage: frevo new <problem|representation|method|ranking> <Name>");
        String name = args.get(1);
        if (!name.matches("[A-Z][A-Za-z0-9]*"))
            throw new IllegalArgumentException("'" + name + "' is not a class name; use something like MyProblem");
        String template = switch (args.get(0).toLowerCase()) {
            case "problem" -> PROBLEM;
            case "representation" -> REPRESENTATION;
            case "method" -> METHOD;
            case "ranking" -> RANKING;
            default -> throw new IllegalArgumentException("Unknown kind '" + args.get(0)
                    + "'. Use problem, representation, method or ranking.");
        };
        Path file = Path.of("src", "main", "java", "frevo", args.get(0).toLowerCase() + "s", name + ".java");
        if (Files.exists(file))
            throw new IllegalArgumentException(file + " exists already");
        if (!Files.isDirectory(file.getParent()))
            throw new IllegalArgumentException("Run this in the FREVO directory (" + file.getParent() + " not found)");
        Files.writeString(file, template.replace("NAME", name));
        System.out.println("Created " + file);
        System.out.println("Fill in the TODOs, then try it:  ./frevo info " + name
                + (args.get(0).equalsIgnoreCase("problem") ? "   and   ./frevo run problem=" + name : ""));
    }
}
