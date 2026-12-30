package frevo.ui;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import frevo.core.Components;
import frevo.core.Components.Description;
import frevo.core.Components.Kind;
import frevo.core.Components.Parameter;
import frevo.core.Experiment;
import frevo.core.GameProblem;
import frevo.core.Json;
import frevo.core.Problem;
import frevo.core.Results;
import frevo.core.SingleProblem;
import frevo.core.Sweep;
import frevo.export.Export;
import frevo.export.Generator.Language;
import frevo.report.Summary;

/**
 * The workbench: a small web server that shows FREVO in a browser. It serves
 * the pages (plain HTML and JavaScript from the class path) and a JSON
 * interface to the catalogue, to running experiments and to stored results.
 * Everything it stores is the same {@code results/} directory the command
 * line uses.
 */
public final class Server {

    private final HttpServer http;
    private final Path results, examples;
    private final Jobs jobs;

    /**
     * @param port      port to listen on; 0 picks a free one
     * @param directory working directory: results go to {@code results/} below it, examples are read from {@code experiments/}
     */
    public Server(int port, Path directory) throws IOException {
        results = directory.resolve("results");
        examples = directory.resolve("experiments");
        jobs = new Jobs(results);
        // Local use only: the server listens on the loopback address.
        http = HttpServer.create(new InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), port), 0);
        http.createContext("/", this::handle);
        http.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "frevo-http");
            t.setDaemon(true);
            return t;
        }));
    }

    public void start() {
        http.start();
    }

    public void stop() {
        http.stop(0);
    }

    public int port() {
        return http.getAddress().getPort();
    }

    public String url() {
        return "http://localhost:" + port() + "/";
    }

    // --------------------------------------------------------------- routing

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        try {
            if (!path.startsWith("/api/")) {
                serveFile(exchange, path.equals("/") ? "/index.html" : path);
                return;
            }
            Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
            Object body = null;
            if (exchange.getRequestMethod().equals("POST")) {
                String text = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                body = text.isBlank() ? Json.object() : Json.read(text);
            }
            send(exchange, 200, "application/json", Json.write(api(path.substring(5), query, body)));
        } catch (IllegalArgumentException e) { // something the user can fix
            send(exchange, 400, "application/json", Json.write(Json.object("error", String.valueOf(e.getMessage()))));
        } catch (Exception e) {
            e.printStackTrace();
            send(exchange, 500, "application/json", Json.write(Json.object("error", e.toString())));
        }
    }

    private Object api(String path, Map<String, String> query, Object body) throws IOException {
        String[] parts = path.split("/");
        switch (parts[0]) {
            case "components":
                return components();
            case "examples":
                return examples();
            case "check":
                return check((String) Json.map(body).get("text"));
            case "jobs":
                if (parts.length == 1 && body != null) {
                    Map<String, Object> request = Json.map(body);
                    return Jobs.describe(jobs.start((String) request.get("text"), (String) request.get("name")), false);
                }
                if (parts.length == 1) {
                    List<Object> list = new ArrayList<>();
                    for (Jobs.Job j : jobs.all())
                        list.add(0, Jobs.describe(j, false)); // newest first
                    return list;
                }
                Jobs.Job job = jobs.get(Integer.parseInt(parts[1]));
                if (parts.length == 2)
                    return Jobs.describe(job, true);
                switch (parts[2]) {
                    case "stop" -> jobs.stop(job);
                    case "pause" -> jobs.pause(job, true);
                    case "resume" -> jobs.pause(job, false);
                    case "replay" -> {
                        return jobs.replayCurrent(job, Long.parseLong(query.getOrDefault("seed", "1")));
                    }
                    default -> throw new IllegalArgumentException("Unknown action " + parts[2]);
                }
                return Jobs.describe(job, false);
            case "results":
                if (parts.length == 1)
                    return storedResults();
                Path directory = resultDirectory(query.get("name"));
                switch (parts[1]) {
                    case "summary":
                        return summary(directory);
                    case "retest":
                        return retest(directory, Integer.parseInt(query.getOrDefault("trials", "100")));
                    case "run":
                        return run(runFile(directory, query));
                    case "replay":
                        return replay(runFile(directory, query), query);
                    case "export":
                        return export(runFile(directory, query), query);
                    case "delete":
                        if (body == null)
                            throw new IllegalArgumentException("Deleting needs a POST request");
                        delete(directory);
                        return Json.object("deleted", query.get("name"));
                    default:
                        throw new IllegalArgumentException("Unknown request results/" + parts[1]);
                }
            default:
                throw new IllegalArgumentException("Unknown request " + path);
        }
    }

    // ------------------------------------------------------------- catalogue

    private static Object components() {
        Map<String, Object> all = new LinkedHashMap<>();
        for (Kind kind : Kind.values()) {
            List<Object> list = new ArrayList<>();
            for (Description d : Components.all(kind)) {
                List<Object> parameters = new ArrayList<>();
                for (Parameter p : d.parameters())
                    parameters.add(Json.object("name", p.name(), "type", p.type(), "doc", p.doc(), "default",
                            p.defaultValue(), "shown", p.shownDefault(), "fine", p.fine(), "min", Double.isInfinite(p.min()) ? null : p.min(), "max", Double
                                    .isInfinite(p.max()) ? null : p.max(), "choices", p.choices()));
                Map<String, Object> entry = Json.object("name", d.name(), "doc", d.doc(), "parameters", parameters);
                if (kind == Kind.PROBLEM) {
                    Problem problem = (Problem) Components.create(kind, d.name());
                    entry.put("game", problem instanceof GameProblem);
                    entry.put("roles", problem instanceof GameProblem g && g.roles() != null ? List.of(g.roles())
                            : List.of());
                }
                list.add(entry);
            }
            all.put(kind.key(), list);
        }
        return all;
    }

    private Object examples() throws IOException {
        List<Object> list = new ArrayList<>();
        if (!Files.isDirectory(examples))
            return list;
        try (Stream<Path> files = Files.walk(examples, 2)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".frevo")).sorted().toList()) {
                String text = Files.readString(file);
                String first = text.lines().filter(l -> l.startsWith("#")).findFirst().orElse("#").substring(1).trim();
                list.add(Json.object("name", examples.relativize(file).toString().replace(".frevo", "").replace('\\',
                        '/'), "summary", first, "text", text));
            }
        }
        return list;
    }

    /** Validates experiment text without running it: which variants it has, or what is wrong with it. */
    private static Object check(String text) {
        try {
            List<Sweep.Variant> variants = Sweep.parse(text == null ? "" : text, "experiment", List.of());
            List<Object> list = new ArrayList<>();
            int possible = 0;
            for (Sweep.Variant v : variants) {
                Experiment e = v.experiment();
                if (e.component(Kind.PROBLEM) == null)
                    return Json.object("ok", false, "error", "Choose a problem.");
                e.format();
                Problem problem = e.newProblem();
                String reason = e.newMethod().unsupported(problem, e.newRepresentation());
                if (reason == null && e.componentName(Kind.RANKING) != null)
                    reason = e.newRanking().unsupported(problem);
                if (reason == null)
                    possible++;
                list.add(Json.object("label", v.label(), "runs", e.runs, "problem", reason == null ? "" : reason,
                        "inputs", problem.inputs(), "outputs", problem.outputs()));
            }
            if (possible == 0)
                return Json.object("ok", false, "error", "This combination does not work: " + Json.map(list.get(0)).get(
                        "problem") + ".", "variants", list);
            return Json.object("ok", true, "error", "", "variants", list, "ranking", String.valueOf(variants.get(0)
                    .experiment().componentName(Kind.RANKING)));
        } catch (IllegalArgumentException e) {
            return Json.object("ok", false, "error", String.valueOf(e.getMessage()));
        }
    }

    // --------------------------------------------------------------- results

    private static final String SAFE = "[A-Za-z0-9+=._,-]+";

    private Path resultDirectory(String name) {
        if (name == null || !name.matches(SAFE) || name.startsWith("."))
            throw new IllegalArgumentException("No such result: " + name);
        Path directory = results.resolve(name);
        if (!Files.isDirectory(directory))
            throw new IllegalArgumentException("No such result: " + name);
        return directory;
    }

    private static Path runFile(Path directory, Map<String, String> query) {
        String variant = query.getOrDefault("variant", "");
        if (!variant.isEmpty() && (!variant.matches(SAFE) || variant.startsWith(".")))
            throw new IllegalArgumentException("No such variant: " + variant);
        Path file = (variant.isEmpty() ? directory : directory.resolve(variant)).resolve(String.format("run-%03d.json",
                Integer.parseInt(query.getOrDefault("run", "0"))));
        if (!Files.exists(file))
            throw new IllegalArgumentException("No such run");
        return file;
    }

    private Object storedResults() throws IOException {
        List<Object> list = new ArrayList<>();
        if (!Files.isDirectory(results))
            return list;
        List<Path> directories;
        try (Stream<Path> children = Files.list(results)) {
            directories = children.filter(Files::isDirectory).toList();
        }
        List<Map<String, Object>> entries = new ArrayList<>();
        for (Path directory : directories) {
            int runs = 0, variants = 0;
            long modified = 0;
            try (Stream<Path> files = Files.walk(directory, 2)) {
                for (Path f : files.filter(p -> p.getFileName().toString().matches("run-\\d+\\.json")).toList()) {
                    runs++;
                    modified = Math.max(modified, Files.getLastModifiedTime(f).toMillis());
                }
            }
            try (Stream<Path> children = Files.list(directory)) {
                variants = (int) children.filter(Files::isDirectory).count();
            }
            if (runs > 0)
                entries.add(Json.object("name", directory.getFileName().toString(), "runs", runs, "variants", Math.max(1,
                        variants), "modified", modified));
        }
        entries.sort((a, b) -> Long.compare((Long) b.get("modified"), (Long) a.get("modified")));
        list.addAll(entries);
        return list;
    }

    private Object summary(Path directory) throws IOException {
        List<Summary.Group> groups = Summary.load(directory);
        List<Object> list = new ArrayList<>();
        for (Summary.Group g : groups) {
            list.add(Json.object("label", g.label, "variant", g.variant, "runs", g.runs.size(), "mean",
                    g.mean, "deviation", g.deviation, "median", g.median, "min", g.min, "max", g.max, "solved", g.solved,
                    "evaluationsToSolve", g.evaluationsToSolve, "evaluations", g.meanEvaluations, "seconds",
                    g.meanSeconds, "finals", g.finals, "meanCurve", g.meanCurve, "minCurve", g.minCurve, "maxCurve",
                    g.maxCurve, "deviationCurve", g.deviationCurve));
        }
        Results.Run first = groups.get(0).runs.get(0);
        Problem problem = first.experiment().newProblem();
        return Json.object("name", directory.getFileName().toString(), "problem", first.experiment().component(
                Kind.PROBLEM), "noisy", problem instanceof SingleProblem && problem.noisy(), "settings", first.experiment().format(), "groups", list);
    }

    /** The final best candidate of every run on conditions it has not seen; see {@link Summary#retest}. */
    private static Object retest(Path directory, int trials) throws IOException {
        if (trials < 1 || trials > 10_000)
            throw new IllegalArgumentException("The number of trials must be between 1 and 10000");
        List<Summary.Group> groups = Summary.load(directory);
        Summary.retest(groups, trials, false);
        List<Object> list = new ArrayList<>();
        for (Summary.Group g : groups)
            list.add(g.retests == null ? null : Json.object("scores", g.retests, "mean", Summary.mean(g.retests),
                    "deviation", Summary.deviation(g.retests)));
        return Json.object("trials", trials, "groups", list);
    }

    private static Object run(Path file) throws IOException {
        Results.Run run = Results.load(file);
        List<Object> champions = new ArrayList<>();
        for (Results.Candidate c : run.champions())
            champions.add(Json.object("population", c.population(), "generation", c.generation(), "fitness", c
                    .fitness()));
        Map<String, Object> populations = new LinkedHashMap<>();
        run.populations().forEach((name, members) -> {
            List<Object> list = new ArrayList<>();
            for (Results.Candidate c : members)
                list.add(Json.object("fitness", c.fitness(), "summary", c.representation().summary()));
            populations.put(name, list);
        });
        return Json.object("run", run.run(), "seed", run.seed(), "columns", run.columns(), "rows", run.rows(),
                "champions", champions, "populations", populations, "settings", run.experiment().format());
    }

    /** The stored candidate a request means: ?population=&rank= or ?population=&generation=. */
    private static Results.Candidate candidate(Results.Run run, Map<String, String> query) {
        String population = query.getOrDefault("population", run.populations().keySet().iterator().next());
        if (query.containsKey("generation")) {
            int generation = Integer.parseInt(query.get("generation"));
            Results.Candidate candidate = null;
            for (Results.Candidate c : run.champions())
                if (c.population().equals(population) && c.generation() <= generation)
                    candidate = c;
            if (candidate == null)
                throw new IllegalArgumentException("No champion stored up to generation " + generation);
            return candidate;
        }
        List<Results.Candidate> members = run.populations().get(population);
        int rank = Integer.parseInt(query.getOrDefault("rank", "0"));
        if (members == null || rank < 0 || rank >= members.size())
            throw new IllegalArgumentException("No such candidate");
        return members.get(rank);
    }

    private static Object replay(Path file, Map<String, String> query) throws IOException {
        Results.Run run = Results.load(file);
        Results.Candidate candidate = candidate(run, query);
        Map<String, Object> replay = Results.describe(Results.replay(run, candidate, Long.parseLong(query.getOrDefault(
                "seed", "1"))));
        replay.put("candidate", Json.object("population", candidate.population(), "generation", candidate.generation(),
                "fitness", candidate.fitness(), "summary", candidate.representation().summary()));
        return replay;
    }

    /**
     * A stored candidate as source code, with what the page needs to let the
     * user try the controller: the names of its inputs and outputs and the
     * range every input had in a replay.
     */
    private static Object export(Path file, Map<String, String> query) throws IOException {
        Results.Run run = Results.load(file);
        Results.Candidate candidate = candidate(run, query);
        Language language = Language.of(query.getOrDefault("language", "c"));
        Export.Code code;
        try {
            code = Export.code(run, candidate, language);
        } catch (UnsupportedOperationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        Problem problem = run.experiment().newProblem();
        List<Object> ranges = new ArrayList<>();
        double[][] seen = Export.observe(run, candidate, 2000);
        for (int i = 0; i < problem.inputs(); i++) {
            double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
            for (double[] row : seen) {
                low = Math.min(low, row[i]);
                high = Math.max(high, row[i]);
            }
            ranges.add(seen.length == 0 ? new double[] { -1, 1 } : new double[] { low, high });
        }
        List<Object> languages = new ArrayList<>();
        for (Language l : Language.values())
            languages.add(Json.object("key", l.key, "title", l.title, "description", l.description));
        return Json.object("language", language.key, "file", code.file(), "source", code.source(), "selfTest",
                language.selfTest, "selfTestSteps", code.selfTestSteps(), "precisionLoss", code.precisionLoss(),
                "inputs", List.of(problem.inputNames()), "outputs", List.of(problem.outputNames()), "ranges", ranges,
                "languages",
                languages);
    }

    private static void delete(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path f : files.sorted(java.util.Comparator.reverseOrder()).toList())
                Files.delete(f);
        }
    }

    // ------------------------------------------------------------- transport

    private static Map<String, String> query(String raw) {
        Map<String, String> map = new LinkedHashMap<>();
        if (raw == null)
            return map;
        for (String pair : raw.split("&")) {
            int equals = pair.indexOf('=');
            if (equals > 0)
                map.put(URLDecoder.decode(pair.substring(0, equals), StandardCharsets.UTF_8), URLDecoder.decode(pair
                        .substring(equals + 1), StandardCharsets.UTF_8));
        }
        return map;
    }

    private static void serveFile(HttpExchange exchange, String path) throws IOException {
        if (!path.matches("/[A-Za-z0-9._-]+")) {
            send(exchange, 404, "text/plain", "Not found");
            return;
        }
        try (InputStream in = Server.class.getResourceAsStream("/frevo/web" + path)) {
            if (in == null) {
                send(exchange, 404, "text/plain", "Not found");
                return;
            }
            String type = path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "text/javascript" : path
                    .endsWith(".css") ? "text/css" : path.endsWith(".svg") ? "image/svg+xml" : path.endsWith(".png") ? "image/png" : "application/octet-stream";
            byte[] bytes = in.readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
            exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        }
    }

    private static void send(HttpExchange exchange, int status, String type, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
