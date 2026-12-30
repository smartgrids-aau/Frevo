package frevo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import frevo.core.Components;
import frevo.core.Components.Description;
import frevo.core.Components.Kind;
import frevo.core.Experiment;
import frevo.core.Json;
import frevo.methods.GA;
import frevo.problems.CartPole;

/** The plumbing: JSON, the component catalogue, settings and experiment files. */
class CoreTest {

    @Test
    void jsonRoundTrip() {
        Map<String, Object> data = Json.object("name", "a \"quoted\"\nline", "numbers", new double[] { 1, -2.5, 1e-9 },
                "nested", Json.object("list", List.of(1, "two", true)), "nothing", null, "integer", 42);
        Object back = Json.read(Json.pretty(data));
        assertEquals(Json.write(data), Json.write(back));
        assertEquals("a \"quoted\"\nline", Json.map(back).get("name"));
        assertEquals(-2.5, Json.doubles(Json.map(back).get("numbers"))[1]);
    }

    @Test
    void jsonKeepsFullPrecision() {
        double value = 0.1 + 0.2;
        assertEquals(value, Json.doubles(Json.read(Json.write(new double[] { value })))[0]);
    }

    @Test
    void jsonRejectsGarbage() {
        assertThrows(IllegalArgumentException.class, () -> Json.read("{\"a\": 1,}"));
        assertThrows(IllegalArgumentException.class, () -> Json.read("[1, 2] trailing"));
    }

    @Test
    void catalogueFindsAllKinds() {
        for (Kind kind : Kind.values())
            assertFalse(Components.all(kind).isEmpty(), "no " + kind.key() + " found");
        assertNotNull(Components.find(Kind.PROBLEM, "xor"), "names are case-insensitive");
        assertNotNull(Components.find(Kind.METHOD, "frevo.methods.GA"), "full class names work");
    }

    @Test
    void everyComponentIsDocumented() {
        for (Description d : Components.all()) {
            assertTrue(d.doc().length() > 30, d.name() + " needs an @Info text");
            assertTrue(d.doc().indexOf(". ") > 0 && d.doc().indexOf(". ") < 140 || d.doc().length() < 140,
                    d.name() + ": the first sentence of @Info is shown in lists and must be short");
            for (Components.Parameter p : d.parameters())
                assertTrue(p.doc().length() > 10, d.name() + "." + p.name() + " needs a description");
        }
    }

    @Test
    void settingsAreParsedAndChecked() {
        GA ga = new GA();
        Components.set(ga, "population", "80");
        assertEquals(80, ga.population);
        CartPole pole = new CartPole();
        Components.set(pole, "task", "swing_up");
        assertEquals(CartPole.Task.SWING_UP, pole.task);
        Components.set(pole, "velocities", "no");
        assertFalse(pole.velocities);

        assertTrue(assertThrows(IllegalArgumentException.class, () -> Components.set(ga, "population", "many"))
                .getMessage().contains("not valid"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> Components.set(ga, "elite", "1.5"))
                .getMessage().contains("between"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> Components.set(ga, "populaton", "5"))
                .getMessage().contains("population"), "the error lists the settings that exist");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> Components.find(Kind.PROBLEM, "Nope"))
                .getMessage().contains("Xor"), "the error lists the components that exist");
    }

    @Test
    void experimentTextRoundTrip() {
        Experiment e = Experiment.parse("""
                # a comment
                problem = CartPole          # trailing comment
                problem.poles = 2
                representation = RecurrentNet
                method = CellularEA
                method.generations = 7
                runs = 3
                seed = 99
                """);
        assertEquals(2, ((CartPole) e.newProblem()).poles);
        assertEquals(7, e.newMethod().generations);
        Experiment again = Experiment.parse(e.format());
        assertEquals(e.format(), again.format());
        assertEquals(e.format(), Experiment.from(e.describe()).format());
        assertTrue(e.format().contains("ranking = Absolute"), "the ranking defaults to what fits the problem");
    }

    @Test
    void experimentErrorsNameTheLine() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Experiment.parse("problem = Xor\nmehtod = GA\n"));
        assertTrue(error.getMessage().contains("line 2"), error.getMessage());
    }

    @Test
    void changingAComponentDropsItsOldSettings() {
        Experiment e = new Experiment().set("problem", "CartPole").set("problem.poles", "2").set("problem", "Xor");
        assertNotNull(e.newProblem());
    }

    @Test
    void impossibleCombinationsAreExplained() {
        Experiment game = new Experiment().set("problem", "Pong").set("ranking", "Absolute");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> game.run(0)).getMessage().contains("tournament"));
        Experiment roles = new Experiment().set("problem", "PredatorPrey");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> roles.run(0)).getMessage().contains("co-evolution"));
        Experiment single = new Experiment().set("problem", "Xor").set("method", "Coevolution");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> single.run(0)).getMessage().contains("roles"));
    }

    @Test
    void shippedExperimentFilesAreValid() throws Exception {
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("experiments"))) {
            for (java.nio.file.Path file : files.filter(f -> f.toString().endsWith(".frevo")).toList()) {
                Experiment e = Experiment.load(file);
                String problem = e.format(); // creates every component and checks every setting
                assertTrue(problem.contains("problem = "), file.toString());
                assertEquals(null, e.newMethod().unsupported(e.newProblem(), e.newRepresentation()), file.toString());
            }
        }
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("experiments/benchmark"))) {
            for (java.nio.file.Path file : files.filter(f -> f.toString().endsWith(".frevo")).toList()) {
                var variants = frevo.core.Sweep.parse(java.nio.file.Files.readString(file), "benchmark", java.util.List.of());
                assertTrue(variants.size() > 1, file + " compares something");
                for (var variant : variants)
                    assertTrue(variant.experiment().format().contains("problem = "), file.toString());
            }
        }
    }

    @Test
    void resultsOfAnEarlierVersionOfAComponentCanStillBeRead() {
        Experiment e = new Experiment();
        e.set("problem", "Xor");
        java.util.Map<String, Object> stored = e.describe();
        frevo.core.Json.map(frevo.core.Json.map(stored.get("method")).get("settings")).put("lucky", 0.1); // a setting the GA once had
        Experiment restored = Experiment.from(stored);
        assertTrue(restored.format().contains("method = GA") && !restored.format().contains("lucky"), restored.format());
    }

    /** What a user reads after a mistake names the thing that is wrong. */
    @Test
    void messagesNameWhatIsWrong() {
        String[][] cases = { //
                { "problem=PredatorPrey method=GA", "GA evolves one population, but PredatorPrey has different roles" },
                { "problem=Xor method=Coevolution", "Coevolution needs a game with different roles, and Xor has none" },
                { "problem=Xor representation=NeatNet method=CMAES", "CMAES adapts a vector of numbers, and NeatNet" },
                { "problem=Xor runs=x", "runs must be a whole number, not 'x'" },
                { "problem=Xor method.population=2", "GA.population must be at least 4, not 2" },
                { "problem=Xor method.elite=NaN", "GA.elite must be between 0 and 1, not NaN" } };
        for (String[] c : cases) {
            String message = assertThrows(IllegalArgumentException.class, () -> {
                Experiment e = new Experiment();
                for (String setting : c[0].split(" "))
                    e.set(setting.split("=")[0], setting.split("=")[1]);
                e.run(0);
            }, c[0]).getMessage();
            assertTrue(message.contains(c[1]), c[0] + ": " + message);
        }
    }
}
