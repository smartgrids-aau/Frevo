package frevo.export;

import java.util.List;

import frevo.export.Model.Assign;
import frevo.export.Model.Binary;
import frevo.export.Model.Call;
import frevo.export.Model.Element;
import frevo.export.Model.Expr;
import frevo.export.Model.If;
import frevo.export.Model.Input;
import frevo.export.Model.Loop;
import frevo.export.Model.Num;
import frevo.export.Model.Output;
import frevo.export.Model.Read;
import frevo.export.Model.Select;
import frevo.export.Model.Stmt;
import frevo.export.Model.Target;
import frevo.export.Model.Var;

/**
 * Turns a {@link Model} into source code. One generator serves all languages:
 * they differ only in the handful of places collected in {@link Language}.
 *
 * <p>Every generated controller has the same three operations, named the way
 * the language likes them: <i>reset</i> (forget everything), <i>step</i>
 * (inputs in, outputs out) and <i>self test</i> (replays a recorded sequence
 * of inputs and returns how far the outputs are from what the controller
 * produced inside FREVO - a check that the code survived the trip to the
 * target, compiler and number format included).
 */
public final class Generator {

    /** The languages a controller can be exported to. */
    public enum Language {
        C("c", "C", "controller.c", "Plain C99: a function to call from any C or C++ program.",
                "cc -DCONTROLLER_MAIN controller.c -lm && ./a.out"),
        ARDUINO("arduino", "Arduino", "controller.ino", "An Arduino sketch: the controller plus setup() and loop() to fill in.",
                "put it into a folder named 'controller', open it in the Arduino IDE, upload, and read the serial monitor"),
        PYTHON("python", "Python", "controller.py", "A Python class without dependencies.", "python3 controller.py"),
        JAVA("java", "Java", "Controller.java", "A Java class.", "javac Controller.java && java Controller"),
        CSHARP("csharp", "C#", "Controller.cs", "A C# class, usable as it is in Unity.",
                "add it to your project (Unity: the Assets folder) and log new Controller().SelfTest() once"),
        JAVASCRIPT("javascript", "JavaScript", "controller.js", "A JavaScript class for browsers and Node.js.",
                "node controller.js"),
        C_FIXED("c-fixed", "C (fixed-point)", "controller.c",
                "Plain C99 with integer arithmetic only, for processors without a floating-point unit.",
                "cc -DCONTROLLER_MAIN controller.c && ./a.out"),
        ARDUINO_FIXED("arduino-fixed", "Arduino (fixed-point)", "controller.ino",
                "An Arduino sketch with integer arithmetic only: 12 to 30 % faster on boards without a floating-point unit (Uno, Nano, Mega).",
                "put it into a folder named 'controller', open it in the Arduino IDE, upload, and read the serial monitor");

        /** What the user types, how the language is written, the usual file name. */
        public final String key, title, file;
        public final String description;
        /** How to run the self test of the generated file. */
        public final String selfTest;

        Language(String key, String title, String file, String description, String selfTest) {
            this.key = key;
            this.title = title;
            this.file = file;
            this.description = description;
            this.selfTest = selfTest;
        }

        public static Language of(String name) {
            for (Language l : values())
                if (l.key.equalsIgnoreCase(name) || l.name().equalsIgnoreCase(name) || (name.equalsIgnoreCase("c#")
                        && l == CSHARP) || (name.equalsIgnoreCase("js") && l == JAVASCRIPT))
                    return l;
            throw new IllegalArgumentException("Unknown language '" + name + "'. Available: c, arduino, python, java, "
                    + "csharp, javascript, c-fixed, arduino-fixed");
        }

        boolean cLike() {
            return this == C || this == ARDUINO || fixed();
        }

        /** Integer arithmetic only (Q16.16, see {@link FixedPoint}). */
        public boolean fixed() {
            return this == C_FIXED || this == ARDUINO_FIXED;
        }

        boolean arduino() {
            return this == ARDUINO || this == ARDUINO_FIXED;
        }

        public boolean singlePrecision() {
            return this != PYTHON && this != JAVASCRIPT && !fixed();
        }
    }

    /** What the header of the generated file says about the controller. */
    public record Info(String origin, String[] inputNames, String[] outputNames) {
    }

    /** A recorded sequence for the self test: per step the inputs and the outputs FREVO computed. */
    public record Recording(double[][] inputs, double[][] outputs) {
    }

    private final Model model;
    private final Language language;
    private final StringBuilder out = new StringBuilder();
    private int indent;

    private Generator(Model model, Language language) {
        this.model = model;
        this.language = language;
    }

    /** The source code of the controller in the given language. */
    public static String generate(Model model, Language language, Info info, Recording recording) {
        Generator g = new Generator(model, language);
        if (language == Language.PYTHON)
            g.python(info, recording);
        else
            g.braces(info, recording);
        return g.out.toString();
    }

    // ---------------------------------------------------------------- output

    private void line(String text) {
        out.append("    ".repeat(indent)).append(text).append('\n');
    }

    private void line() {
        out.append('\n');
    }

    private void header(String open, String prefix, String close, Info info) {
        if (!open.isEmpty())
            line(open);
        line(prefix + model.name + " controller, exported from FREVO.");
        if (info.origin() != null && !info.origin().isEmpty())
            line(prefix + info.origin());
        line(prefix.stripTrailing());
        line(prefix + "Call reset once, then step for every decision: " + model.inputs + " input"
                + (model.inputs == 1 ? "" : "s") + " in, " + model.outputs + " output" + (model.outputs == 1 ? "" : "s")
                + " (each within 0..1) out.");
        line(prefix + "The inputs have to arrive in the units and ranges of the simulation the controller");
        line(prefix + "was evolved in.");
        if (language.fixed()) {
            line(prefix + "All numbers are fixed-point: 32-bit integers that hold the value times 65536");
            line(prefix + "(Q16.16, range -32768 to 32767.99998, resolution 0.000015). Give inputs as");
            line(prefix + "FX(0.5) or (int) (0.5 * 65536); outputs come back the same way, divide by 65536.");
            line(prefix + "No floating point is used anywhere in the controller.");
            line(prefix + "The self test replays a recorded sequence and returns the largest deviation from");
            line(prefix + "the simulation of this code in FREVO. The calculation is exact integer arithmetic,");
            line(prefix + "so anything but 0 means the code is not working as it did in FREVO.");
        } else {
            line(prefix + "The self test replays a recorded sequence and returns the largest deviation");
            line(prefix + "from the original outputs; anything above 0.001 means the code is not working");
            line(prefix + "as it did in FREVO.");
        }
        line(prefix.stripTrailing());
        for (int i = 0; i < model.inputs; i++)
            line(prefix + "input  " + i + ": " + info.inputNames()[i]);
        for (int i = 0; i < model.outputs; i++)
            line(prefix + "output " + i + ": " + info.outputNames()[i]);
        for (String note : model.notes) {
            line(prefix.stripTrailing());
            StringBuilder row = new StringBuilder();
            for (String word : note.split(" ")) { // wrapped like the rest of the header
                if (row.length() + word.length() > 84) {
                    line(prefix + row.toString().stripTrailing());
                    row.setLength(0);
                }
                row.append(word).append(' ');
            }
            line(prefix + row.toString().stripTrailing());
        }
        if (language == Language.C || language == Language.C_FIXED) {
            String t = language.fixed() ? "int32_t" : "float";
            line(prefix.stripTrailing());
            line(prefix + "To use it from another file, declare:");
            line(prefix + "    void  controller_reset(void);");
            line(prefix + "    void  controller_step(const " + t + " inputs[" + model.inputs + "], " + t + " outputs["
                    + model.outputs + "]);");
            line(prefix + "    " + t + " controller_selftest(void);");
        }
        if (!close.isEmpty())
            line(close);
    }

    private String number(double v, boolean integer) {
        if (integer)
            return String.valueOf((long) v);
        if (language.fixed())
            return String.valueOf(FixedPoint.raw(v));
        if (language.singlePrecision())
            return Float.toString((float) v) + "f";
        return Double.toString(v);
    }

    private String values(Var v) {
        StringBuilder text = new StringBuilder();
        int perRow = v.integer ? 16 : language.singlePrecision() || language.fixed() ? 8 : 5;
        for (int i = 0; i < v.values.length; i++)
            text.append(i > 0 ? i % perRow == 0 ? ",\n" + "    ".repeat(indent + 2) : ", " : "").append(number(
                    v.values[i], v.integer));
        return text.toString();
    }

    private double[] flatten(double[][] rows) {
        int width = rows.length == 0 ? 0 : rows[0].length;
        double[] all = new double[rows.length * width];
        for (int r = 0; r < rows.length; r++)
            System.arraycopy(rows[r], 0, all, r * width, width);
        return all;
    }

    // ----------------------------------------------------------- expressions

    /** How a variable is written where it is used. */
    private String name(Var v) {
        boolean member = model.state.contains(v) || (model.tables.contains(v) && (language == Language.PYTHON
                || language == Language.JAVASCRIPT));
        if (!member)
            return v.name;
        return switch (language) {
            case PYTHON -> "self." + v.name;
            case JAVASCRIPT -> "this." + v.name;
            default -> v.name;
        };
    }

    private String expr(Expr e) {
        if (e instanceof Num n)
            return number(n.value(), n.integer());
        if (e instanceof Read r)
            return name(r.variable());
        if (e instanceof Element el) {
            String element = name(el.array()) + "[" + top(el.index()) + "]";
            // On small Arduinos constant tables live in flash memory and are read through a macro.
            if (language.arduino() && model.tables.contains(el.array()))
                return (el.array().integer ? "FREVO_INT(" : language.fixed() ? "FREVO_FX(" : "FREVO_FLOAT(") + element + ")";
            return element;
        }
        if (e instanceof Input i)
            return "inputs[" + top(i.index()) + "]";
        if (e instanceof Binary b && b.operator().equals("-") && b.left() instanceof Num zero && zero.value() == 0)
            return "-" + expr(b.right());
        if (e instanceof Binary b && language.fixed() && "+-*/".contains(b.operator())
                && !Model.isInteger(b.left()) && !Model.isInteger(b.right()))
            return switch (b.operator()) {
                case "+" -> "fx_add(";
                case "-" -> "fx_sub(";
                case "*" -> "fx_mul(";
                default -> "fx_div(";
            } + top(b.left()) + ", " + top(b.right()) + ")";
        if (e instanceof Binary b)
            return "(" + expr(b.left()) + " " + (language == Language.PYTHON ? b.operator().replace("&&", "and")
                    .replace("||", "or") : b.operator()) + " " + expr(b.right()) + ")";
        if (e instanceof Select s)
            return language == Language.PYTHON ? "(" + expr(s.whenTrue()) + " if " + expr(s.condition()) + " else "
                    + expr(s.whenFalse()) + ")" : "(" + expr(s.condition()) + " ? " + expr(s.whenTrue()) + " : " + expr(
                            s.whenFalse()) + ")";
        Call c = (Call) e;
        StringBuilder arguments = new StringBuilder();
        for (Expr a : c.arguments())
            arguments.append(arguments.length() > 0 ? ", " : "").append(top(a));
        boolean cast = (language == Language.JAVA || language == Language.CSHARP) && !simple(c.function());
        return function(c.function()) + "(" + arguments + ")" + (cast ? ")" : "");
    }

    /** An expression where it needs no brackets around it: the right side of an assignment, a condition. */
    private String top(Expr e) {
        String text = expr(e);
        boolean bracketed = e instanceof Select || (e instanceof Binary && text.startsWith("("));
        return bracketed ? text.substring(1, text.length() - 1) : text;
    }

    private String function(String f) {
        return switch (language) {
            case C_FIXED, ARDUINO_FIXED -> "fx_" + f;
            case C, ARDUINO -> switch (f) {
                case "min" -> "fminf";
                case "max" -> "fmaxf";
                case "abs" -> "fabsf";
                default -> f + "f";
            };
            case JAVA -> simple(f) ? "Math." + f : "(float) (Math." + f;
            // Math rather than MathF: it exists in every version of .NET and Unity
            case CSHARP -> (simple(f) ? "Math." : "(float) (Math.") + Character.toUpperCase(f.charAt(0)) + f.substring(1);
            case JAVASCRIPT -> "Math." + f;
            case PYTHON -> simple(f) ? f : "math." + f;
        };
    }

    /** min, max and abs keep the type of their arguments everywhere; exp and tanh return a double in Java and C#. */
    private static boolean simple(String function) {
        return function.equals("min") || function.equals("max") || function.equals("abs");
    }

    private String target(Target t) {
        if (t instanceof Var v)
            return name(v);
        if (t instanceof Element el)
            return name(el.array()) + "[" + top(el.index()) + "]";
        return "outputs[" + top(((Output) t).index()) + "]";
    }

    private void statements(List<Stmt> statements) {
        boolean python = language == Language.PYTHON;
        for (Stmt s : statements) {
            if (s instanceof Assign a) {
                line(target(a.target()) + " = " + top(a.value()) + (python ? "" : ";"));
            } else if (s instanceof Loop l) {
                String c = l.counter().name, from = top(l.from()), to = top(l.to());
                line(python ? "for " + c + " in range(" + (from.equals("0") ? "" : from + ", ") + to + "):"
                        : "for (" + c + " = " + from + "; " + c + " < " + to + "; " + c + "++) {");
                indent++;
                statements(l.body());
                indent--;
                if (!python)
                    line("}");
            } else if (s instanceof If i) {
                line(python ? "if " + top(i.condition()) + ":" : "if (" + top(i.condition()) + ") {");
                indent++;
                statements(i.then());
                indent--;
                if (!i.otherwise().isEmpty()) {
                    line(python ? "else:" : "} else {");
                    indent++;
                    statements(i.otherwise());
                    indent--;
                }
                if (!python)
                    line("}");
            }
        }
    }

    // ------------------------------------------------- C, Java, C#, JavaScript

    private void braces(Info info, Recording recording) {
        Language l = language;
        boolean c = l.cLike(), js = l == Language.JAVASCRIPT, cs = l == Language.CSHARP, java = l == Language.JAVA;
        boolean fx = l.fixed();
        String ft = fx ? "fx_t" : "float"; // the type of real numbers in C-like code
        String real = js ? "let" : ft, whole = js ? "let" : "int";
        header("/*", " * ", " */", info);

        if (c) {
            line(l.arduino() ? "#include <Arduino.h>" : fx ? "#include <stdint.h>" : "#include <math.h>");
            if (l.arduino() && fx)
                line("#include <stdint.h>");
            if (l.arduino()) {
                line("#if defined(__AVR__)   /* small boards: keep the tables in flash memory, not in RAM */");
                line("#define FREVO_TABLE PROGMEM");
                line("#define FREVO_FLOAT(x) pgm_read_float(&(x))");
                line("#define FREVO_FX(x) ((fx_t) pgm_read_dword(&(x)))");
                line("#define FREVO_INT(x) ((int) pgm_read_word(&(x)))");
                line("#else");
                line("#define FREVO_TABLE");
                line("#define FREVO_FLOAT(x) (x)");
                line("#define FREVO_FX(x) (x)");
                line("#define FREVO_INT(x) (x)");
                line("#endif");
            }
            line();
            if (fx) {
                line();
                for (String helper : FixedPoint.C_HELPERS.split("\n"))
                    line(helper);
            }
            line("#define CONTROLLER_INPUTS " + model.inputs);
            line("#define CONTROLLER_OUTPUTS " + model.outputs);
            line();
        } else if (cs) {
            line("using System;");
            line();
            line("public sealed class Controller");
            line("{");
            indent++;
            line("public const int Inputs = " + model.inputs + ";");
            line("public const int Outputs = " + model.outputs + ";");
            line();
        } else if (java) {
            line("public final class Controller {");
            line();
            indent++;
            line("public static final int INPUTS = " + model.inputs + ";");
            line("public static final int OUTPUTS = " + model.outputs + ";");
            line();
        } else {
            line("class Controller {");
            line();
            indent++;
        }

        // constant tables
        if (js) {
            line("constructor() {");
            indent++;
            for (Var t : model.tables)
                line("this." + t.name + " = [" + values(t) + "];");
            line("this.reset();");
            indent--;
            line("}");
            line();
        } else {
            for (Var t : model.tables) {
                String type = t.integer ? "int" : ft;
                if (c)
                    line("static const " + type + " " + t.name + "[" + t.size + "]" + (l.arduino()
                            ? " FREVO_TABLE" : "") + " = { " + values(t) + " };");
                else
                    line("private static " + (cs ? "readonly " : "final ") + type + "[] " + t.name + " = { " + values(t)
                            + " };");
            }
            for (Var s : model.state) {
                String type = s.integer ? "int" : ft;
                if (c)
                    line("static " + type + " " + s.name + (s.size > 0 ? "[" + s.size + "]" : "") + ";");
                else
                    line("private " + type + (s.size > 0 ? "[] " + s.name + " = new " + type + "[" + s.size + "]" : " "
                            + s.name) + ";");
            }
            line();
        }
        // reset
        line(c ? "void controller_reset(void) {" : cs ? "public void Reset()" : js ? "reset() {" : "public void reset() {");
        if (cs)
            line("{");
        indent++;
        for (Var s : model.state) {
            if (s.size == 0)
                line(name(s) + " = " + number(s.values[0], s.integer) + ";");
            else if (js)
                line(name(s) + " = new Array(" + s.size + ").fill(0);");
            else if (c)
                line("for (int i = 0; i < " + s.size + "; i++) " + s.name + "[i] = 0;");
            else
                line((java ? "java.util.Arrays.fill(" + s.name + ", 0f)" : "Array.Clear(" + s.name + ", 0, " + s.size
                        + ")") + ";");
        }
        indent--;
        line("}");
        line();

        // step
        if (c)
            line("void controller_step(const " + ft + " inputs[CONTROLLER_INPUTS], " + ft
                    + " outputs[CONTROLLER_OUTPUTS]) {");
        else if (cs) {
            line("public float[] Step(float[] inputs)");
            line("{");
        } else
            line(js ? "step(inputs) {" : "public float[] step(float[] inputs) {");
        indent++;
        if (!c)
            line(js ? "const outputs = new Array(" + model.outputs + ").fill(0);" : "float[] outputs = new float["
                    + model.outputs + "];");
        for (Var v : model.locals) {
            if (v.size > 0)
                line(js ? "const " + v.name + " = new Array(" + v.size + ").fill(0);" : c ? ft + " " + v.name + "["
                        + v.size + "] = { 0 };" : "float[] " + v.name + " = new float[" + v.size + "];");
            else
                line((v.integer ? whole : real) + " " + v.name + " = 0;");
        }
        statements(model.step);
        if (!c)
            line("return outputs;");
        indent--;
        line("}");
        line();

        // self test
        int steps = recording.inputs().length;
        String in = values(new Var("", false, 0, flatten(recording.inputs())));
        String expected = values(new Var("", false, 0, flatten(recording.outputs())));
        if (c) {
            boolean flash = l.arduino(); // the recording goes to flash memory too
            String load = fx ? "FREVO_FX" : "FREVO_FLOAT";
            line(ft + " controller_selftest(void) {");
            indent++;
            line("static const " + ft + " in[]" + (flash ? " FREVO_TABLE" : "") + " = { " + in + " };");
            line("static const " + ft + " expected[]" + (flash ? " FREVO_TABLE" : "") + " = { " + expected + " };");
            line(ft + " inputs[CONTROLLER_INPUTS], outputs[CONTROLLER_OUTPUTS], worst = 0;");
            line("controller_reset();");
            line("for (int step = 0; step < " + steps + "; step++) {");
            line("    for (int i = 0; i < CONTROLLER_INPUTS; i++)");
            line("        inputs[i] = " + (flash ? load + "(in[step * CONTROLLER_INPUTS + i])"
                    : "in[step * CONTROLLER_INPUTS + i]") + ";");
            line("    controller_step(inputs, outputs);");
            line("    for (int o = 0; o < CONTROLLER_OUTPUTS; o++)");
            line("        worst = " + (fx ? "fx_max(worst, fx_abs(" : "fmaxf(worst, fabsf(") + "outputs[o] - " + (flash
                    ? load + "(expected[step * CONTROLLER_OUTPUTS + o])" : "expected[step * CONTROLLER_OUTPUTS + o]")
                    + "));");
            line("}");
            line("controller_reset();");
            line("return worst;");
            indent--;
            line("}");
            if (l == Language.C || l == Language.C_FIXED) {
                line();
                line("#ifdef CONTROLLER_MAIN   /* try it: cc -DCONTROLLER_MAIN controller.c" + (fx ? "" : " -lm")
                        + " && ./a.out */");
                line("#include <stdio.h>");
                line("int main(void) {");
                line("    printf(\"self test, should be close to 0: %g\\n\", " + (fx ? "FX_TO_FLOAT(controller_selftest())"
                        : "controller_selftest()") + ");");
                line("    return 0;");
                line("}");
                line("#endif");
            }
        } else {
            String floats = js ? "const" : "float[]";
            line(cs ? "public float SelfTest()" : js ? "selfTest() {" : "public float selfTest() {");
            if (cs)
                line("{");
            indent++;
            line(floats + " input = " + (js ? "[" : "{ ") + in + (js ? "];" : " };"));
            line(floats + " expected = " + (js ? "[" : "{ ") + expected + (js ? "];" : " };"));
            line((js ? "let" : "float") + " worst = 0;");
            line((cs ? "Reset" : js ? "this.reset" : "reset") + "();");
            line("for (" + (js ? "let" : "int") + " step = 0; step < " + steps + "; step++) {");
            indent++;
            if (js)
                line("const result = this.step(input.slice(step * " + model.inputs + ", (step + 1) * " + model.inputs
                        + "));");
            else {
                line("float[] now = new float[" + model.inputs + "];");
                line((cs ? "Array.Copy" : "System.arraycopy") + "(input, step * " + model.inputs + ", now, 0, "
                        + model.inputs + ");");
                line("float[] result = " + (cs ? "Step" : "step") + "(now);");
            }
            line("for (" + (js ? "let" : "int") + " o = 0; o < " + model.outputs + "; o++)");
            line("    worst = Math." + (cs ? "Max" : "max") + "(worst, Math." + (cs ? "Abs" : "abs") + "(result[o] - expected[step * "
                    + model.outputs + " + o]));");
            indent--;
            line("}");
            line((cs ? "Reset" : js ? "this.reset" : "reset") + "();");
            line("return worst;");
            indent--;
            line("}");
            if (java) {
                line();
                line("public static void main(String[] args) {");
                line("    System.out.println(\"self test, should be close to 0: \" + new Controller().selfTest());");
                line("}");
            }
            indent--;
            line("}");
        }
        if (js) {
            line();
            line("if (typeof module !== \"undefined\") {   // Node.js; in a browser the class is simply there");
            line("    module.exports = { Controller };");
            line("    if (require.main === module)");
            line("        console.log(\"self test, should be close to 0:\", new Controller().selfTest());");
            line("}");
        }
        if (l.arduino()) {
            line();
            line("/* ---- Your robot: read the sensors, call the controller, drive the actuators. ---- */");
            line();
            line("void setup() {");
            line("    Serial.begin(9600);");
            line("    Serial.print(\"self test, should be close to 0: \");");
            line("    Serial.println(" + (fx ? "FX_TO_FLOAT(controller_selftest())" : "controller_selftest()") + ", 6);");
            line("    controller_reset();");
            line("}");
            line();
            line("void loop() {");
            line("    " + ft + " in[CONTROLLER_INPUTS], out[CONTROLLER_OUTPUTS];");
            for (int i = 0; i < model.inputs; i++)
                line("    in[" + i + "] = " + (fx ? "FX(0)" : "0") + ";   /* TODO: " + info.inputNames()[i] + " */");
            line("    controller_step(in, out);");
            for (int i = 0; i < model.outputs; i++)
                line("    /* TODO: use out[" + i + "] (0..1" + (fx ? ", times 65536" : "") + "): " + info.outputNames()[i]
                        + " */");
            line("    delay(20);");
            line("}");
        }
    }

    // ---------------------------------------------------------------- Python

    private void python(Info info, Recording recording) {
        header("\"\"\"", "", "\"\"\"", info);
        line("import math");
        line();
        line();
        line("class Controller:");
        indent++;
        line("INPUTS = " + model.inputs);
        line("OUTPUTS = " + model.outputs);
        line();
        line("def __init__(self):");
        indent++;
        for (Var t : model.tables)
            line("self." + t.name + " = [" + values(t) + "]");
        line("self.reset()");
        indent--;
        line();
        line("def reset(self):");
        indent++;
        for (Var s : model.state)
            line("self." + s.name + " = " + (s.size == 0 ? number(s.values[0], s.integer) : "[0.0] * " + s.size));
        if (model.state.isEmpty())
            line("pass");
        indent--;
        line();
        line("def step(self, inputs):");
        indent++;
        line("outputs = [0.0] * " + model.outputs);
        for (Var v : model.locals)
            if (v.size > 0)
                line(v.name + " = [0.0] * " + v.size);
        statements(model.step);
        line("return outputs");
        indent--;
        line();
        line("def self_test(self):");
        indent++;
        line("data = [" + values(new Var("", false, 0, flatten(recording.inputs()))) + "]");
        line("expected = [" + values(new Var("", false, 0, flatten(recording.outputs()))) + "]");
        line("worst = 0.0");
        line("self.reset()");
        line("for step in range(" + recording.inputs().length + "):");
        line("    result = self.step(data[step * " + model.inputs + ":(step + 1) * " + model.inputs + "])");
        line("    for o in range(" + model.outputs + "):");
        line("        worst = max(worst, abs(result[o] - expected[step * " + model.outputs + " + o]))");
        line("self.reset()");
        line("return worst");
        indent--;
        indent--;
        line();
        line();
        line("if __name__ == \"__main__\":");
        line("    print(\"self test, should be close to 0:\", Controller().self_test())");
    }
}
