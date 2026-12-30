package frevo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import frevo.core.Evolution;
import frevo.core.Experiment;
import frevo.core.Representation;
import frevo.core.Results;
import frevo.export.Export;
import frevo.export.FixedPoint;
import frevo.export.Generator.Language;
import frevo.export.Model;
import frevo.export.Simulator;

/**
 * The export of controllers as source code. The generated code is compiled
 * and run with whatever of gcc, g++, python3, node and javac is installed;
 * its self test must report that it computes what the controller computes.
 */
class ExportTest {

    /** Every representation, with the settings that change the shape of its code. */
    private static final String VARIANTS = """
            FeedForwardNet
            FeedForwardNet hidden=
            FeedForwardNet hidden=4,3
            RecurrentNet
            RecurrentNet activation=LINEAR hidden=0 iterations=1
            SpikingNet
            SpikingNet recurrent=true
            MealyMachine
            MealyMachine states=1 tests=1
            NeatNet
            NeatNet recurrent=true
            """;

    private static List<String> variants() {
        return VARIANTS.lines().toList();
    }

    /** A controller of the given kind that has seen some evolution: random, then mutated many times. */
    private static Representation controller(String variant, int inputs, int outputs) {
        String[] parts = variant.split(" ");
        Experiment e = new Experiment();
        e.set("problem", "Xor");
        e.set("representation", parts[0]);
        for (int i = 1; i < parts.length; i++) {
            String[] setting = parts[i].split("=", 2);
            e.set("representation." + setting[0], setting.length > 1 ? setting[1] : "");
        }
        Random random = new Random(variant.hashCode());
        Representation r = e.newRepresentation();
        r.init(inputs, outputs, random);
        for (int i = 0; i < 60; i++)
            r.mutate(random);
        return r;
    }

    private static String[] names(String prefix, int n) {
        String[] names = new String[n];
        for (int i = 0; i < n; i++)
            names[i] = prefix + i;
        return names;
    }

    private static Export.Code export(String variant, Language language) {
        return Export.code(controller(variant, 5, 3), language, "test: " + variant, names("sensor ", 5), names("motor ",
                3), new double[0][]);
    }

    // ------------------------------------------------------------- the model

    @Test
    void everyModelComputesWhatItsControllerComputes() {
        Random random = new Random(3);
        for (String variant : variants()) {
            Representation r = controller(variant, 4, 2);
            Simulator simulator = new Simulator(r.model(), false);
            r.reset();
            for (int step = 0; step < 200; step++) {
                double[] inputs = random.doubles(4, -2, 2).toArray();
                double[] expected = r.step(inputs), actual = simulator.step(inputs);
                for (int o = 0; o < expected.length; o++)
                    assertEquals(expected[o], actual[o], 1e-12, variant + ", step " + step);
            }
            r.reset(); // and the model forgets like the controller does
            simulator.reset();
            double[] inputs = { 0.3, -0.2, 0.9, 0.1 };
            assertEquals(r.step(inputs)[0], simulator.step(inputs)[0], 1e-12, variant + " after reset");
        }
    }

    /** A network whose model is not the network. */
    public static class BrokenNet extends frevo.representations.FeedForwardNet {
        @Override
        public Model model() {
            Model m = super.model();
            m.tables.get(0).values[0] += 0.5;
            return m;
        }
    }

    @Test
    void aWrongModelIsNoticedWhenExporting() {
        Representation broken = new BrokenNet();
        broken.init(3, 1, new Random(1));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> Export.code(broken, Language.C, "",
                names("in", 3), names("out", 1), new double[0][]));
        assertTrue(e.getMessage().contains("does not compute"), e.getMessage());
    }

    @Test
    void theCodeSaysWhatItIs() {
        for (Language language : Language.values()) {
            String source = export("RecurrentNet", language).source();
            assertTrue(source.contains("exported from FREVO"), language.key);
            assertTrue(source.contains("input  4: sensor 4") && source.contains("output 2: motor 2"), language.key);
            assertTrue(source.contains("test: RecurrentNet"), language.key);
        }
        assertEquals(Language.CSHARP, Language.of("C#"));
        assertThrows(IllegalArgumentException.class, () -> Language.of("cobol"));
    }

    @Test
    void aStoredRunIsExportedWithWhatItsSensorsSaw() throws IOException {
        Experiment e = Experiment.parse("problem = CartPole\nmethod.generations = 3\nmethod.population = 10\n");
        Evolution evolution = e.run(1);
        Results.Run run = Results.read(frevo.core.Json.read(frevo.core.Json.write(Results.describe(evolution))));
        Results.Candidate best = run.best(run.populations().keySet().iterator().next());
        double[][] seen = Export.observe(run, best, 100);
        assertTrue(seen.length > 0 && seen[0].length == 4, "inputs of a replay are recorded");
        Export.Code code = Export.code(run, best, Language.PYTHON);
        assertTrue(code.source().contains("Evolved for the problem CartPole"), code.source().substring(0, 300));
        assertTrue(code.selfTestSteps() > 16, "the self test starts with observed inputs");
    }

    // ------------------------------------------------- the code really runs

    @TempDir
    Path directory;

    /** Runs a command in the test directory and returns what it printed. */
    private String run(String... command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "timeout: " + String.join(" ", command));
        assertEquals(0, process.exitValue(), String.join(" ", command) + "\n" + output);
        return output;
    }

    private boolean installed(String program) throws InterruptedException {
        try {
            Process p = new ProcessBuilder(program, "--version").redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            // A program that exists but fails (the Microsoft Store stub of python3 on Windows) counts as missing.
            // simavr is the exception: it knows no --version and ends with an error whatever it is asked.
            return p.waitFor(20, TimeUnit.SECONDS) && (p.exitValue() == 0 || program.equals("simavr"));
        } catch (IOException e) {
            return false;
        }
    }

    /** The self test prints "...: <largest deviation>" as its last line. */
    private static void assertSelfTestPassed(String output, String what) {
        List<String> lines = new ArrayList<>(output.strip().lines().toList());
        lines.removeIf(l -> l.startsWith("Picked up"));
        String last = lines.get(lines.size() - 1);
        double deviation = Double.parseDouble(last.substring(last.lastIndexOf(' ') + 1));
        assertTrue(deviation < 1e-4, what + ": self test deviates by " + deviation);
    }

    /** The path of a program that was compiled in the test directory ("./name" on Unix, name.exe on Windows). */
    private String built(String name) {
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        return directory.resolve(windows ? name + ".exe" : name).toString();
    }

    /** The command that starts Python: python3 where there is one, else python. */
    private String python() throws InterruptedException {
        return installed("python3") ? "python3" : "python";
    }

    private void write(Export.Code code) throws IOException {
        Files.writeString(directory.resolve(code.file()), code.source());
    }

    @Test
    void exportedCRuns() throws Exception {
        assumeTrue(installed("gcc"), "gcc is not installed");
        for (String variant : variants()) {
            write(export(variant, Language.C));
            String warnings = run("gcc", "-std=c99", "-Wall", "-Wextra", "-Werror", "-DCONTROLLER_MAIN", "-o", "controller",
                    "controller.c", "-lm");
            assertEquals("", warnings.strip(), variant);
            assertSelfTestPassed(run(built("controller")), variant);
        }
    }

    // ----------------------------------------------------------- fixed point

    @Test
    void fixedPointFunctionsAreCloseToTheRealOnes() {
        for (double x = -11; x <= 10.3; x += 0.0137) {
            double exact = Math.exp(x), fixed = FixedPoint.toDouble(FixedPoint.exp(FixedPoint.raw(x)));
            assertTrue(Math.abs(fixed - exact) <= 2e-5 + exact * 2e-4, "exp(" + x + ") = " + fixed + " instead of " + exact);
        }
        assertEquals(Integer.MAX_VALUE, FixedPoint.exp(FixedPoint.raw(12)), "saturates");
        assertEquals(0, FixedPoint.exp(FixedPoint.raw(-12)));
        for (double x = -7; x <= 7; x += 0.0173)
            assertEquals(Math.tanh(x), FixedPoint.toDouble(FixedPoint.tanh(FixedPoint.raw(x))), 3e-4, "tanh " + x);
        assertEquals(0.75, FixedPoint.toDouble(FixedPoint.mul(FixedPoint.raw(1.5), FixedPoint.raw(0.5))), 1e-9);
        assertEquals(-3.0, FixedPoint.toDouble(FixedPoint.div(FixedPoint.raw(1.5), FixedPoint.raw(-0.5))), 1e-9);
        assertEquals(Integer.MAX_VALUE, FixedPoint.div(FixedPoint.raw(1), 0), "division by zero saturates");
    }

    /** The C helpers avoid 64-bit arithmetic; they must still give the integers of the definition in Java. */
    @Test
    void fixedPointHelpersInCAreBitExact() throws Exception {
        assumeTrue(installed("gcc"), "gcc is not installed");
        List<Integer> values = new ArrayList<>(List.of(0, 1, -1, 2, -2, 3, 32767, 32768, -32768, 65535, 65536, 65537, -65535,
                -65536, -65537, 131072, 94548, 680999, 681000, -726799, -726800, 1 << 30, Integer.MAX_VALUE,
                Integer.MAX_VALUE - 1, Integer.MIN_VALUE, Integer.MIN_VALUE + 1));
        Random random = new Random(5);
        for (int i = 0; i < 400; i++)
            values.add(random.nextInt() >> random.nextInt(31)); // of every size
        StringBuilder expected = new StringBuilder(), table = new StringBuilder();
        for (int a : values) {
            table.append(a == Integer.MIN_VALUE ? "(-2147483647 - 1)" : String.valueOf(a)).append(",");
            for (int b : values) {
                expected.append(FixedPoint.add(a, b)).append(' ').append(FixedPoint.sub(a, b)).append(' ').append(FixedPoint
                        .mul(a, b)).append(' ').append(FixedPoint.div(a, b)).append('\n');
                expected.append(FixedPoint.div(FixedPoint.ONE, b)).append('\n');
            }
        }
        for (int x = -800000; x < 800000; x += 7)
            expected.append(FixedPoint.exp(x)).append(' ').append(FixedPoint.tanh(x)).append('\n');
        Files.writeString(directory.resolve("helpers.c"), "#include <stdint.h>\n#include <stdio.h>\n" + FixedPoint.C_HELPERS
                + "static const int32_t v[] = {" + table + "};\nint main(void) {\n    int n = sizeof v / sizeof *v;\n"
                + "    for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {\n"
                + "        printf(\"%d %d %d %d\\n\", fx_add(v[i], v[j]), fx_sub(v[i], v[j]), fx_mul(v[i], v[j]), fx_div(v[i], v[j]));\n"
                + "        printf(\"%d\\n\", fx_div(65536, v[j]));\n    }\n"
                + "    for (int32_t x = -800000; x < 800000; x += 7) printf(\"%d %d\\n\", fx_exp(x), fx_tanh(x));\n    return 0;\n}\n");
        // The sanitizer turns undefined behaviour, which another compiler might resolve differently, into an error.
        run("gcc", "-std=c99", "-O2", "-Wall", "-fsanitize=undefined", "-fno-sanitize-recover", "-o", "helpers", "helpers.c");
        String[] want = expected.toString().split("\n"), got = run(built("helpers")).replace("\r", "").split("\n");
        assertEquals(want.length, got.length);
        for (int i = 0; i < want.length; i++)
            assertEquals(want[i], got[i], "line " + i);
    }

    @Test
    void fixedPointStaysCloseToTheController() {
        Random random = new Random(11);
        for (String variant : List.of("FeedForwardNet", "FeedForwardNet hidden=4,3", "RecurrentNet", "NeatNet",
                "NeatNet recurrent=true")) {
            Representation r = controller(variant, 5, 3);
            Simulator fixed = Simulator.fixedPoint(r.model());
            r.reset();
            double worst = 0;
            for (int step = 0; step < 300; step++) {
                double[] inputs = random.doubles(5, -1, 1).toArray();
                double[] expected = r.step(inputs), actual = fixed.step(inputs);
                for (int o = 0; o < expected.length; o++)
                    worst = Math.max(worst, Math.abs(expected[o] - actual[o]));
            }
            assertTrue(worst < 0.01, variant + ": fixed point is off by " + worst);
            assertTrue(!fixed.overflowed(), variant);
        }
    }

    @Test
    void fixedPointKeepsTheControllerGoodAtItsProblem() {
        Experiment e = Experiment.parse("problem = CartPole\nmethod.generations = 15\nmethod.population = 20\n");
        Evolution evolution = e.run(1);
        Results.Run run = Results.read(frevo.core.Json.read(frevo.core.Json.write(Results.describe(evolution))));
        Results.Candidate best = run.best("");
        double[] fixed = Export.performance(run, best, Language.C_FIXED, 5);
        double[] single = Export.performance(run, best, Language.C, 5);
        assertEquals(fixed[0], single[0], 1e-12, "the original is the original");
        assertTrue(Math.abs(fixed[0] - fixed[1]) < 0.02 * Math.max(1e-9, fixed[0]) + 1e-3,
                "fixed point " + fixed[1] + " against " + fixed[0]);
        assertTrue(Math.abs(single[0] - single[1]) < 0.02 * Math.max(1e-9, single[0]) + 1e-3);
        assertEquals(null, Export.performance(Results.read(frevo.core.Json.read(frevo.core.Json.write(Results.describe(
                Experiment.parse("problem = Pong\nmethod.generations = 2\nmethod.population = 4\n").run(1))))),
                best, Language.C_FIXED, 1), "games are left alone");
    }

    @Test
    void aControllerThatDoesNotFitFixedPointIsRefused() {
        Experiment e = Experiment.parse("problem = Xor\nrepresentation = FeedForwardNet\nrepresentation.range = 100000\n");
        Representation big = e.newRepresentation();
        big.init(5, 3, new Random(2));
        IllegalStateException refused = assertThrows(IllegalStateException.class, () -> Export.code(big,
                Language.C_FIXED, "", names("in", 5), names("out", 3), new double[0][]));
        assertTrue(refused.getMessage().contains("does not fit"), refused.getMessage());
        Export.code(big, Language.C, "", names("in", 5), names("out", 3), new double[0][]); // other languages are fine
    }

    @Test
    void fixedPointCodeUsesNoFloatingPoint() {
        for (String variant : variants()) {
            for (Language language : List.of(Language.C_FIXED, Language.ARDUINO_FIXED)) {
                String source = export(variant, language).source();
                String body = source.substring(source.indexOf("#define CONTROLLER_INPUTS"));
                body = body.substring(0, body.indexOf("controller_selftest"));
                assertTrue(!body.contains("float") && !body.contains("double") && !body.contains("expf"),
                        variant + " (" + language.key + ") has floating point in the controller:\n" + body);
            }
        }
    }

    @Test
    void exportedFixedPointCRuns() throws Exception {
        assumeTrue(installed("gcc"), "gcc is not installed");
        for (String variant : variants()) {
            Export.Code code = export(variant, Language.C_FIXED);
            write(code);
            String warnings = run("gcc", "-std=c99", "-Wall", "-Wextra", "-Werror", "-DCONTROLLER_MAIN", "-o", "controller",
                    "controller.c");
            assertEquals("", warnings.strip(), variant);
            // exact integer arithmetic: the target must reproduce the simulation to the last bit
            String output = run(built("controller")).strip();
            assertTrue(output.endsWith(" 0"), variant + ": " + output);
            assertTrue(code.precisionLoss() < 0.1 || variant.startsWith("Mealy") || variant.startsWith("Spiking"),
                    variant + ": fixed point differs from the controller by " + code.precisionLoss());
        }
    }

    @Test
    void exportedFixedPointArduinoSketchRuns() throws Exception {
        assumeTrue(installed("g++"), "g++ is not installed");
        Path stub = Path.of("src/test/resources/arduino-stub").toAbsolutePath();
        for (String variant : List.of("RecurrentNet", "MealyMachine", "NeatNet recurrent=true")) {
            String sketch = export(variant, Language.ARDUINO_FIXED).source() + "\nint main() { setup(); return 0; }\n";
            Files.writeString(directory.resolve("sketch.cpp"), sketch);
            run("g++", "-Wall", "-Werror", "-I", stub.toString(), "-o", "sketch", "sketch.cpp");
            String output = run(built("sketch")).strip();
            assertTrue(output.endsWith(" 0"), variant + ": " + output); // exact integer arithmetic: no deviation at all
        }
    }

    @Test
    void exportedArduinoSketchRuns() throws Exception {
        assumeTrue(installed("g++"), "g++ is not installed");
        Path stub = Path.of("src/test/resources/arduino-stub").toAbsolutePath();
        for (String variant : List.of("RecurrentNet", "MealyMachine", "NeatNet recurrent=true")) {
            // What the Arduino IDE does with a sketch: compile it as C++ and call setup().
            String sketch = export(variant, Language.ARDUINO).source() + "\nint main() { setup(); return 0; }\n";
            Files.writeString(directory.resolve("sketch.cpp"), sketch);
            run("g++", "-Wall", "-Werror", "-I", stub.toString(), "-o", "sketch", "sketch.cpp");
            assertSelfTestPassed(run(built("sketch")), variant);
        }
    }

    /**
     * The sketch on the processor of an Arduino Uno: compiled with avr-g++, where the tables go to flash
     * memory, and run in the simulator simavr.
     */
    @ParameterizedTest
    @ValueSource(strings = { "RecurrentNet", "SpikingNet recurrent=true", "MealyMachine", "NeatNet recurrent=true" })
    void exportedSketchRunsOnAnAvr(String variant) throws Exception {
        assumeTrue(installed("avr-g++") && installed("simavr"), "avr-g++ and simavr are not installed");
        Path stub = Path.of("src/test/resources/avr-stub").toAbsolutePath();
        String sketch = export(variant, Language.ARDUINO).source()
                + "\nint main() { setup(); while (!(UCSR0A & _BV(TXC0))) {} cli(); sleep_cpu(); return 0; }\n";
        Files.writeString(directory.resolve("sketch.cpp"), sketch);
        run("avr-g++", "-mmcu=atmega328p", "-DF_CPU=16000000UL", "-Os", "-Wall", "-Werror", "-I", stub.toString(), "-o",
                "sketch.elf", "sketch.cpp", "-lm");
        String output = run("timeout", "60", "simavr", "-m", "atmega328p", "-f", "16000000", "sketch.elf");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("close to 0: ([-0-9.]+[0-9])").matcher(output);
        assertTrue(m.find(), "no self test in the output of the simulator: " + output);
        assertTrue(Double.parseDouble(m.group(1)) < 1e-4, variant + ": self test on the AVR deviates by " + m.group(1));
    }

    /**
     * The fixed-point sketch on the processor of an Arduino Uno (no floating point unit, 16-bit int, tables in flash
     * memory), compiled with avr-g++ and run in the simulator simavr. Integer arithmetic: the deviation must be 0.
     */
    @ParameterizedTest
    @ValueSource(strings = { "RecurrentNet", "SpikingNet recurrent=true", "MealyMachine", "NeatNet recurrent=true" })
    void exportedFixedPointSketchRunsOnAnAvr(String variant) throws Exception {
        assumeTrue(installed("avr-g++") && installed("simavr"), "avr-g++ and simavr are not installed");
        Path stub = Path.of("src/test/resources/avr-stub").toAbsolutePath();
        String sketch = export(variant, Language.ARDUINO_FIXED).source()
                + "\nint main() { setup(); while (!(UCSR0A & _BV(TXC0))) {} cli(); sleep_cpu(); return 0; }\n";
        Files.writeString(directory.resolve("sketch.cpp"), sketch);
        run("avr-g++", "-mmcu=atmega328p", "-DF_CPU=16000000UL", "-Os", "-Wall", "-Werror", "-I", stub.toString(), "-o",
                "sketch.elf", "sketch.cpp", "-lm");
        String output = run("timeout", "60", "simavr", "-m", "atmega328p", "-f", "16000000", "sketch.elf");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("close to 0: ([-0-9.]+[0-9])").matcher(output);
        assertTrue(m.find(), "no self test in the output of the simulator: " + output);
        assertEquals(0.0, Double.parseDouble(m.group(1)), variant + ": fixed-point self test on the AVR");
    }

    @Test
    void exportedPythonRuns() throws Exception {
        assumeTrue(installed("python3") || installed("python"), "python is not installed");
        for (String variant : variants()) {
            write(export(variant, Language.PYTHON));
            assertSelfTestPassed(run(python(), "controller.py"), variant);
        }
    }

    @Test
    void exportedJavaScriptRuns() throws Exception {
        assumeTrue(installed("node"), "node is not installed");
        for (String variant : variants()) {
            write(export(variant, Language.JAVASCRIPT));
            assertSelfTestPassed(run("node", "controller.js"), variant);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "SpikingNet recurrent=true", "NeatNet" })
    void exportedJavaRuns(String variant) throws Exception {
        assumeTrue(installed("javac"), "javac is not installed");
        write(export(variant, Language.JAVA));
        run("javac", "-Xlint:all", "-Werror", "Controller.java");
        assertSelfTestPassed(run("java", "-cp", ".", "Controller"), variant);
    }

    @ParameterizedTest
    @ValueSource(strings = { "SpikingNet recurrent=true", "MealyMachine", "NeatNet" })
    void exportedCSharpRuns(String variant) throws Exception {
        assumeTrue(installed("mcs"), "the C# compiler mcs is not installed");
        write(export(variant, Language.CSHARP));
        Files.writeString(directory.resolve("Main.cs"), """
                public static class Program {
                    public static void Main() {
                        System.Console.WriteLine("self test: " + new Controller().SelfTest().ToString(System.Globalization.CultureInfo.InvariantCulture));
                    }
                }
                """);
        run("mcs", "-out:controller.exe", "Controller.cs", "Main.cs");
        assertSelfTestPassed(run("mono", "controller.exe"), variant);
    }
}
