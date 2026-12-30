package frevo.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import frevo.core.Json;
import frevo.core.Results;

/** The {@code replay} command: runs a stored candidate once more and writes the pictures as a web page. */
final class Replays {

    private Replays() {
    }

    static void command(List<String> args) throws IOException {
        if (args.isEmpty())
            throw new IllegalArgumentException(
                    "usage: frevo replay <result.json> [rank] [--generation n] [--population name] [--seed n] [--out file.html]");
        Path file = Path.of(args.get(0));
        int rank = 0;
        long seed = 1;
        int generation = -1;
        String population = null;
        Path out = Path.of("replay.html");
        for (int i = 1; i < args.size(); i++) {
            switch (args.get(i)) {
                case "--population" -> population = args.get(++i);
                case "--seed" -> seed = Long.parseLong(args.get(++i));
                case "--generation" -> generation = Integer.parseInt(args.get(++i));
                case "--out" -> out = Path.of(args.get(++i));
                default -> rank = Integer.parseInt(args.get(i));
            }
        }
        Results.Run run = Results.load(file);
        Results.Candidate candidate = pick(run, population, rank, generation);
        Results.Replay replay = Results.replay(run, candidate, seed);
        Files.writeString(out, page(run.experiment().name, Json.write(Results.describe(replay))));
        System.out.printf("score %s, %d pictures -> %s%n", java.util.Arrays.toString(replay.scores()),
                replay.trial().frames().size(), out);
    }

    /**
     * A stored candidate of a run: the one with the given rank in the final
     * population, or the champion as of a generation (to see how behaviour
     * developed).
     *
     * @param population null for the first (or only) population
     * @param generation -1 for the final population
     */
    static Results.Candidate pick(Results.Run run, String population, int rank, int generation) {
        if (population == null)
            population = run.populations().keySet().iterator().next();
        List<Results.Candidate> members = run.populations().get(population);
        if (members == null || rank < 0 || rank >= members.size())
            throw new IllegalArgumentException("No candidate " + rank + " in population '" + population
                    + "'. Populations: " + run.populations().keySet());
        if (generation < 0)
            return members.get(rank);
        Results.Candidate candidate = null;
        for (Results.Candidate champion : run.champions())
            if (champion.population().equals(population) && champion.generation() <= generation)
                candidate = champion;
        if (candidate == null)
            throw new IllegalArgumentException("No champion stored up to generation " + generation);
        System.out.printf("champion of generation %d, fitness %.5g%n", candidate.generation(), candidate.fitness());
        return candidate;
    }

    /** A self-contained page: the recorded scenes plus the player script. */
    static String page(String title, String replayJson) throws IOException {
        String player;
        try (var in = Replays.class.getResourceAsStream("/frevo/web/player.js")) {
            if (in == null)
                throw new IOException("player.js is missing from the build");
            player = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        return """
                <!doctype html>
                <html><head><meta charset="utf-8"><title>%s - FREVO replay</title>
                <style>body{font:14px system-ui,sans-serif;margin:24px;background:#f4f5f7;color:#222}
                canvas{background:#fff;border:1px solid #ccd;border-radius:6px;max-width:100%%}
                .bar{margin:10px 0;display:flex;gap:12px;align-items:center}</style></head>
                <body><h2>%s</h2><div id="replay"></div>
                <script>%s</script>
                <script>FrevoPlayer.mount(document.getElementById("replay"), %s);</script>
                </body></html>
                """.formatted(title, title, player, replayJson);
    }
}
