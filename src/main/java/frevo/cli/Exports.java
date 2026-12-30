package frevo.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import frevo.core.Results;
import frevo.export.Export;
import frevo.export.Generator.Language;

/** The {@code export} command: writes a stored candidate as source code. */
final class Exports {

    private Exports() {
    }

    static void command(List<String> args) throws IOException {
        if (args.size() < 2) {
            StringBuilder text = new StringBuilder(
                    "usage: frevo export <result.json> <language> [rank] [--generation n] [--population name] [--out file]\n\nlanguages:\n");
            for (Language l : Language.values())
                text.append(String.format("  %-11s %s%n", l.key, l.description));
            throw new IllegalArgumentException(text.toString().stripTrailing());
        }
        Path file = Path.of(args.get(0));
        Language language = Language.of(args.get(1));
        int rank = 0, generation = -1;
        String population = null;
        Path out = Path.of(language.file);
        for (int i = 2; i < args.size(); i++) {
            switch (args.get(i)) {
                case "--population" -> population = args.get(++i);
                case "--generation" -> generation = Integer.parseInt(args.get(++i));
                case "--out" -> out = Path.of(args.get(++i));
                default -> rank = Integer.parseInt(args.get(i));
            }
        }
        Results.Run run = Results.load(file);
        Results.Candidate candidate = Replays.pick(run, population, rank, generation);
        Export.Code code;
        try {
            code = Export.code(run, candidate, language);
        } catch (UnsupportedOperationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        Files.writeString(out, code.source());
        System.out.printf("%s, fitness %.5g -> %s (%s, %d lines)%n", candidate.representation().summary(),
                candidate.fitness(), out, language.title, code.source().lines().count());
        if (code.precisionLoss() > 1e-3)
            System.out.printf("note: %s changes the outputs of this controller by up to %.2g, see the "
                    + "header of the file%n", language.fixed() ? "fixed-point arithmetic" : "single precision",
                    code.precisionLoss());
        if (language.fixed() || language.singlePrecision()) {
            double[] performance = Export.performance(run, candidate, language, 20);
            if (performance != null)
                System.out.printf("in its problem the controller scores %.4g as it is and %.4g with the arithmetic of %s "
                        + "(mean of 20 trials)%n", performance[0], performance[1], language.title);
        }
        System.out.println("check it on the target: " + language.selfTest);
    }
}
