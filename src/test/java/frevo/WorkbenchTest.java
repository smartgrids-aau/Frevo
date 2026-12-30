package frevo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import frevo.core.Json;
import frevo.ui.Server;

/** The workbench server, driven the way the pages in the browser drive it. */
class WorkbenchTest {

    @TempDir
    Path directory;
    private Server server;
    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void start() throws Exception {
        Files.createDirectories(directory.resolve("experiments"));
        Files.writeString(directory.resolve("experiments/tiny.frevo"), "# A tiny example\nproblem = Xor\n");
        server = new Server(0, directory);
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private HttpResponse<String> send(String path, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(server.url() + path));
        if (body != null)
            request.POST(HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private Object get(String path) throws Exception {
        HttpResponse<String> response = send(path, null);
        assertEquals(200, response.statusCode(), response.body());
        return Json.read(response.body());
    }

    private Map<String, Object> post(String path, Object body) throws Exception {
        HttpResponse<String> response = send(path, Json.write(body));
        assertEquals(200, response.statusCode(), response.body());
        return Json.map(Json.read(response.body()));
    }

    @Test
    void servesThePagesAndTheCatalogue() throws Exception {
        assertTrue(send("", null).body().contains("FREVO workbench"));
        assertEquals(200, send("app.js", null).statusCode());
        assertEquals(404, send("../pom.xml", null).statusCode());
        Map<String, Object> catalogue = Json.map(get("api/components"));
        assertEquals(List.of("problem", "representation", "method", "ranking"), List.copyOf(catalogue.keySet()));
        assertTrue(Json.write(catalogue.get("problem")).contains("\"roles\":[\"prey\",\"predator\"]"));
        assertEquals("tiny", Json.map(Json.list(get("api/examples")).get(0)).get("name"));
    }

    @Test
    void checksAnExperimentBeforeItIsRun() throws Exception {
        Map<String, Object> good = post("api/check", Json.object("text", "problem = Xor\nmethod = GA | CMAES\n"));
        assertEquals(true, good.get("ok"));
        assertEquals(2, Json.list(good.get("variants")).size());

        Map<String, Object> typo = post("api/check", Json.object("text", "problem = Xor\nmethod.populaton = 5\n"));
        assertEquals(false, typo.get("ok"));
        assertTrue(((String) typo.get("error")).contains("population"), "the message helps: " + typo.get("error"));

        Map<String, Object> impossible = post("api/check", Json.object("text", "problem = Pong\nranking = Absolute\n"));
        assertEquals(false, impossible.get("ok"));
        assertTrue(((String) impossible.get("error")).contains("tournament"));
    }

    @Test
    void runsAnExperimentAndShowsItsResults() throws Exception {
        Map<String, Object> job = post("api/jobs", Json.object("text",
                "problem = CartPole\nrepresentation = FeedForwardNet | RecurrentNet\nmethod.generations = 6\nruns = 2\n",
                "name", "poles"));
        int id = (int) Json.number(job.get("id"));
        Map<String, Object> state = job;
        for (int i = 0; i < 400 && !"done".equals(state.get("state")); i++) {
            Thread.sleep(50);
            state = Json.map(get("api/jobs/" + id));
            assertFalse("failed".equals(state.get("state")), String.valueOf(state.get("error")));
        }
        assertEquals("done", state.get("state"));
        assertEquals(4.0, state.get("runsFinished"));
        Map<String, Object> firstRun = Json.map(Json.list(Json.map(Json.list(state.get("variants")).get(0)).get("runs"))
                .get(0));
        assertFalse(Json.list(firstRun.get("bestCurve")).isEmpty(), "the statistics of every generation are reported");

        assertEquals("poles", Json.map(Json.list(get("api/results")).get(0)).get("name"));
        Map<String, Object> summary = Json.map(get("api/results/summary?name=poles"));
        List<Object> groups = Json.list(summary.get("groups"));
        assertEquals(2, groups.size());
        assertEquals("FeedForwardNet", Json.map(groups.get(0)).get("variant"));

        Map<String, Object> run = Json.map(get("api/results/run?name=poles&variant=RecurrentNet&run=1"));
        assertFalse(Json.list(run.get("champions")).isEmpty());
        Map<String, Object> replay = Json.map(get("api/results/replay?name=poles&variant=RecurrentNet&run=1&rank=0"));
        assertFalse(Json.list(replay.get("frames")).isEmpty());
        Map<String, Object> early = Json.map(get("api/results/replay?name=poles&variant=RecurrentNet&run=1&generation=0"));
        assertEquals(0.0, Json.map(early.get("candidate")).get("generation"));

        // The winners on new situations; on a problem without luck they score what they scored.
        Map<String, Object> retest = Json.map(get("api/results/retest?name=poles&trials=3"));
        assertEquals(2, Json.list(retest.get("groups")).size());
        assertEquals(Json.number(Json.map(groups.get(0)).get("mean")), Json.number(Json.map(Json.list(retest.get("groups")).get(0)).get("mean")), 1e-9);
        assertEquals(false, summary.get("noisy"));

        // The same candidate as source code, with what the page needs to try it.
        Map<String, Object> code = Json.map(get("api/results/export?name=poles&variant=RecurrentNet&run=1&rank=0&language=arduino"));
        assertEquals("controller.ino", code.get("file"));
        assertTrue(((String) code.get("source")).contains("void loop()"));
        assertEquals(4, Json.list(code.get("inputs")).size());
        assertEquals(4, Json.list(code.get("ranges")).size());
        assertEquals(8, Json.list(code.get("languages")).size());
        assertEquals(400, send("api/results/export?name=poles&variant=RecurrentNet&run=1&language=cobol", null).statusCode());

        // A second experiment of the same name does not overwrite the first.
        Map<String, Object> again = post("api/jobs", Json.object("text", "problem = Xor\nmethod.generations = 2\n",
                "name", "poles"));
        assertEquals("poles-2", again.get("name"));
        // Let it finish: a job that still writes its results would race with the removal of the test directory.
        int againId = (int) Json.number(again.get("id"));
        for (int i = 0; i < 400 && !"done".equals(Json.map(get("api/jobs/" + againId)).get("state")); i++)
            Thread.sleep(50);

        assertEquals(400, send("api/results/summary?name=..", null).statusCode());
        post("api/results/delete?name=poles", Json.object());
        assertFalse(Files.exists(directory.resolve("results/poles")));
    }

    @Test
    void aRunCanBeWatchedAndStopped() throws Exception {
        Map<String, Object> job = post("api/jobs", Json.object("text",
                "problem = CartPole\nproblem.poles = 2\nproblem.velocities = false\nmethod.generations = 100000\n", "name",
                "endless"));
        int id = (int) Json.number(job.get("id"));
        Map<String, Object> state = job;
        for (int i = 0; i < 400; i++) {
            Thread.sleep(50);
            state = Json.map(get("api/jobs/" + id));
            List<Object> runs = Json.list(Json.map(Json.list(state.get("variants")).get(0)).get("runs"));
            if (Json.number(Json.map(runs.get(0)).get("generations")) >= 3)
                break;
        }
        Map<String, Object> replay = Json.map(get("api/jobs/" + id + "/replay"));
        assertFalse(Json.list(replay.get("frames")).isEmpty(), "the current champion can be watched during the run");
        post("api/jobs/" + id + "/stop", Json.object());
        for (int i = 0; i < 400 && !"stopped".equals(state.get("state")); i++) {
            Thread.sleep(50);
            state = Json.map(get("api/jobs/" + id));
        }
        assertEquals("stopped", state.get("state"));
        assertTrue(Files.exists(directory.resolve("results/endless/run-000.json")), "what was reached is stored");
    }
}
