package frevo.export;

import java.util.ArrayList;
import java.util.List;

/**
 * What a controller computes, written down independently of any programming
 * language: constant tables (weights), variables that persist between steps
 * (the memory), and the statements of one step.
 *
 * <p>This is the middle of the export. A representation describes itself as
 * a model once ({@code Representation.model()}); a generator turns any model
 * into source code of one language. So N representations and M languages
 * need N + M pieces of code, not N × M - the idea of Tomasz Sosnowski's
 * export for FREVO 1.5, which used a subset of C as the middle and a parser
 * to read it back. Here the middle is a data structure, so nothing has to be
 * parsed.
 *
 * <p>The language of a model is deliberately tiny: numbers and integers,
 * arrays of numbers, assignment, counted loops, if/else, arithmetic,
 * comparisons and a few functions. Everything a generator has to know is in
 * the nested types below.
 *
 * <pre>
 * Model m = new Model("Perceptron", inputs, outputs);
 * Var w = m.table("weights", genes);
 * Var sum = m.local("sum");
 * Var o = m.index("o"), i = m.index("i"), g = m.index("g");
 * m.add(set(g, num(0)),
 *       loop(o, 0, outputs,
 *           set(sum, at(w, g)), next(g),                                          // the bias
 *           loop(i, 0, inputs, set(sum, plus(get(sum), times(at(w, g), in(i)))), next(g)),
 *           set(out(o), logistic(get(sum)))));
 * </pre>
 */
public final class Model {

    public final String name;
    public final int inputs, outputs;
    /** Constant arrays. */
    public final List<Var> tables = new ArrayList<>();
    /** Variables that keep their value from one step to the next; reset() restores their initial values. */
    public final List<Var> state = new ArrayList<>();
    /** Variables used within a step only. */
    public final List<Var> locals = new ArrayList<>();
    /** What one step does. */
    public final List<Stmt> step = new ArrayList<>();
    /** Lines of explanation for the header of the generated file. */
    public final List<String> notes = new ArrayList<>();

    public Model(String name, int inputs, int outputs) {
        this.name = name;
        this.inputs = inputs;
        this.outputs = outputs;
    }

    // ------------------------------------------------------------- variables

    /** A named variable: a number, an integer, or an array of numbers. */
    public static final class Var implements Target {
        public final String name;
        public final boolean integer;
        /** Length of the array, or 0 for a single value. */
        public final int size;
        /** Initial values: the content of a table, or the value a state variable starts with. */
        public final double[] values;

        Var(String name, boolean integer, int size, double[] values) {
            this.name = name;
            this.integer = integer;
            this.size = size;
            this.values = values;
        }
    }

    /** A constant array of numbers. */
    public Var table(String name, double[] values) {
        Var v = new Var(name, false, values.length, values.clone());
        tables.add(v);
        return v;
    }

    /** A constant array of integers. */
    public Var table(String name, int[] values) {
        double[] copy = new double[values.length];
        for (int i = 0; i < values.length; i++)
            copy[i] = values[i];
        Var v = new Var(name, true, values.length, copy);
        tables.add(v);
        return v;
    }

    /** An array of numbers that is remembered between steps and starts at zero. */
    public Var state(String name, int size) {
        Var v = new Var(name, false, size, new double[size]);
        state.add(v);
        return v;
    }

    /** An integer that is remembered between steps. */
    public Var stateIndex(String name, int initial) {
        Var v = new Var(name, true, 0, new double[] { initial });
        state.add(v);
        return v;
    }

    /** A number used within a step. */
    public Var local(String name) {
        Var v = new Var(name, false, 0, null);
        locals.add(v);
        return v;
    }

    /** An array of numbers used within a step. */
    public Var local(String name, int size) {
        Var v = new Var(name, false, size, null);
        locals.add(v);
        return v;
    }

    /** An integer used within a step, typically a loop counter. */
    public Var index(String name) {
        Var v = new Var(name, true, 0, null);
        locals.add(v);
        return v;
    }

    public Model add(Stmt... statements) {
        step.addAll(List.of(statements));
        return this;
    }

    public Model note(String line) {
        notes.add(line);
        return this;
    }

    // ----------------------------------------------------------- expressions

    /** Something that has a value. */
    public sealed interface Expr permits Num, Read, Element, Input, Binary, Call, Select {
    }

    /** A constant. */
    public record Num(double value, boolean integer) implements Expr {
    }

    /** The value of a variable. */
    public record Read(Var variable) implements Expr {
    }

    /** An element of an array, also usable as the target of an assignment. */
    public record Element(Var array, Expr index) implements Expr, Target {
    }

    /** An input of the controller. */
    public record Input(Expr index) implements Expr {
    }

    /** Arithmetic (+ - * /), comparison (&lt; &lt;= &gt; &gt;= ==) or logic (&amp;&amp; ||). */
    public record Binary(String operator, Expr left, Expr right) implements Expr {
    }

    /** A function: exp, tanh, min, max or abs. */
    public record Call(String function, List<Expr> arguments) implements Expr {
    }

    /** condition ? whenTrue : whenFalse. */
    public record Select(Expr condition, Expr whenTrue, Expr whenFalse) implements Expr {
    }

    // ------------------------------------------------------------ statements

    /** Where an assignment stores its value: a variable, an array element or an output. */
    public sealed interface Target permits Var, Element, Output {
    }

    /** An output of the controller. */
    public record Output(Expr index) implements Target {
    }

    public sealed interface Stmt permits Assign, Loop, If {
    }

    public record Assign(Target target, Expr value) implements Stmt {
    }

    /**
     * Runs the body with the counter going from {@code from} up to but not
     * including {@code to}. The body must not change what the bounds depend on.
     */
    public record Loop(Var counter, Expr from, Expr to, List<Stmt> body) implements Stmt {
    }

    public record If(Expr condition, List<Stmt> then, List<Stmt> otherwise) implements Stmt {
    }

    /**
     * Whether an expression is a whole number (indices, counters, comparisons) rather than a real one. Matters
     * where real numbers are stored differently, as in fixed-point arithmetic.
     */
    public static boolean isInteger(Expr e) {
        if (e instanceof Num n)
            return n.integer();
        if (e instanceof Read r)
            return r.variable().integer;
        if (e instanceof Element el)
            return el.array().integer;
        if (e instanceof Binary b)
            return switch (b.operator()) {
                case "<", "<=", ">", ">=", "==", "&&", "||" -> true;
                default -> isInteger(b.left()) && isInteger(b.right());
            };
        if (e instanceof Select s)
            return isInteger(s.whenTrue()) && isInteger(s.whenFalse());
        return false; // inputs and function results
    }

    // -------------------------------------------- shorthand for writing models

    public static Expr num(double value) {
        return new Num(value, false);
    }

    public static Expr num(int value) {
        return new Num(value, true);
    }

    public static Expr get(Var variable) {
        return new Read(variable);
    }

    public static Element at(Var array, Expr index) {
        return new Element(array, index);
    }

    public static Element at(Var array, int index) {
        return new Element(array, num(index));
    }

    public static Element at(Var array, Var index) {
        return new Element(array, get(index));
    }

    public static Expr in(Expr index) {
        return new Input(index);
    }

    public static Expr in(Var index) {
        return new Input(get(index));
    }

    public static Output out(Expr index) {
        return new Output(index);
    }

    public static Output out(Var index) {
        return new Output(get(index));
    }

    public static Expr plus(Expr a, Expr b) {
        return new Binary("+", a, b);
    }

    public static Expr minus(Expr a, Expr b) {
        return new Binary("-", a, b);
    }

    public static Expr times(Expr a, Expr b) {
        return new Binary("*", a, b);
    }

    public static Expr over(Expr a, Expr b) {
        return new Binary("/", a, b);
    }

    public static Expr greater(Expr a, Expr b) {
        return new Binary(">", a, b);
    }

    public static Expr call(String function, Expr... arguments) {
        return new Call(function, List.of(arguments));
    }

    public static Expr select(Expr condition, Expr whenTrue, Expr whenFalse) {
        return new Select(condition, whenTrue, whenFalse);
    }

    /** The logistic function 1 / (1 + exp(-x)). */
    public static Expr logistic(Expr x) {
        return over(num(1.0), plus(num(1.0), call("exp", minus(num(0.0), x))));
    }

    /** x limited to 0..1. */
    public static Expr clamp(Expr x) {
        return call("max", num(0.0), call("min", num(1.0), x));
    }

    public static Stmt set(Target target, Expr value) {
        return new Assign(target, value);
    }

    /** counter = counter + 1 */
    public static Stmt next(Var counter) {
        return new Assign(counter, plus(get(counter), num(1)));
    }

    public static Stmt loop(Var counter, int from, int to, Stmt... body) {
        return new Loop(counter, num(from), num(to), List.of(body));
    }

    public static Stmt loop(Var counter, Expr from, Expr to, Stmt... body) {
        return new Loop(counter, from, to, List.of(body));
    }

    public static Stmt when(Expr condition, Stmt... then) {
        return new If(condition, List.of(then), List.of());
    }

    public static Stmt when(Expr condition, Stmt then, Stmt otherwise) {
        return new If(condition, List.of(then), List.of(otherwise));
    }

    public static Stmt when(Expr condition, List<Stmt> then, List<Stmt> otherwise) {
        return new If(condition, then, otherwise);
    }
}
