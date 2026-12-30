package frevo.export;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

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
 * Runs a {@link Model} directly, the way the generated code will run it.
 *
 * <p>Two uses. First, it shows that a model computes the same as the
 * controller it was made from, without any compiler. Second, it can
 * calculate with single precision like the code for microcontrollers and
 * game engines does, which gives the expected values of the self test for
 * those targets - and tells in advance whether the lower precision changes
 * the behaviour.
 */
public final class Simulator {

    private final Model model;
    private final boolean single;
    private final boolean fixed;
    private boolean overflow;
    private final Map<Var, double[]> memory = new IdentityHashMap<>();
    private double[] inputs, outputs;

    /** @param singlePrecision calculate with 32-bit numbers instead of 64-bit ones */
    public Simulator(Model model, boolean singlePrecision) {
        this(model, singlePrecision, false);
    }

    /**
     * A simulator that calculates with the integers of {@link FixedPoint} like the code for processors without
     * floating point does. Real numbers are held as their fixed-point integers; {@link #step} still takes and
     * returns ordinary numbers.
     */
    public static Simulator fixedPoint(Model model) {
        return new Simulator(model, false, true);
    }

    private Simulator(Model model, boolean singlePrecision, boolean fixedPoint) {
        this.model = model;
        this.single = singlePrecision;
        this.fixed = fixedPoint;
        for (Var table : model.tables) {
            double[] values = table.values.clone();
            if (!table.integer)
                for (int i = 0; i < values.length; i++) {
                    if (fixed && Math.abs(values[i]) >= 32768)
                        overflow = true; // the constant itself does not fit
                    values[i] = fixed ? FixedPoint.raw(values[i]) : round(values[i]);
                }
            memory.put(table, values);
        }
        reset();
    }

    /** True if a fixed-point constant or product does not fit into the range of the numbers (about plus or minus 32768). */
    public boolean overflowed() {
        return overflow;
    }

    public void reset() {
        for (Var v : model.state) {
            double[] values = v.values.clone();
            if (fixed && !v.integer)
                for (int i = 0; i < values.length; i++)
                    values[i] = FixedPoint.raw(values[i]);
            memory.put(v, values);
        }
    }

    public double[] step(double[] in) {
        inputs = new double[model.inputs];
        for (int i = 0; i < inputs.length; i++)
            inputs[i] = fixed ? FixedPoint.raw(in[i]) : round(in[i]);
        outputs = new double[model.outputs];
        for (Var v : model.locals)
            memory.put(v, new double[Math.max(1, v.size)]);
        run(model.step);
        if (fixed)
            for (int i = 0; i < outputs.length; i++)
                outputs[i] = FixedPoint.toDouble((int) outputs[i]);
        return outputs;
    }

    /** The outputs for a sequence of inputs, starting from a reset. */
    public double[][] run(double[][] sequence) {
        reset();
        double[][] result = new double[sequence.length][];
        for (int i = 0; i < sequence.length; i++)
            result[i] = step(sequence[i]);
        return result;
    }

    /** Wraps a fixed-point result to 32 bits, noting if it did not fit. */
    private double wrap(long value) {
        if (value > Integer.MAX_VALUE || value < Integer.MIN_VALUE)
            overflow = true;
        return (int) value;
    }

    private double fixedBinary(Binary b, double x, double y) {
        boolean left = Model.isInteger(b.left()), right = Model.isInteger(b.right());
        String op = b.operator();
        boolean comparison = op.equals("<") || op.equals("<=") || op.equals(">") || op.equals(">=") || op.equals("==")
                || op.equals("&&") || op.equals("||");
        if (left != right && !comparison && !op.equals("*") && !op.equals("/"))
            throw new IllegalStateException("A whole number and a real one are mixed in '" + op
                    + "'; fixed-point export cannot tell what is meant");
        long a = (long) x, c = (long) y;
        return switch (op) {
            case "+" -> left && right ? a + c : FixedPoint.add((int) a, (int) c);
            case "-" -> left && right ? a - c : FixedPoint.sub((int) a, (int) c);
            case "*" -> left || right ? wrap(a * c) : wrap((a * c) >> FixedPoint.FRACTION);
            case "/" -> right ? wrap(c == 0 ? 0 : a / c) : FixedPoint.div((int) a, (int) c);
            case "<" -> a < c ? 1 : 0;
            case "<=" -> a <= c ? 1 : 0;
            case ">" -> a > c ? 1 : 0;
            case ">=" -> a >= c ? 1 : 0;
            case "==" -> a == c ? 1 : 0;
            case "&&" -> a != 0 && c != 0 ? 1 : 0;
            case "||" -> a != 0 || c != 0 ? 1 : 0;
            default -> throw new IllegalStateException("Unknown operator " + op);
        };
    }

    private double fixedCall(Call c) {
        int x = (int) value(c.arguments().get(0));
        return switch (c.function()) {
            case "exp" -> FixedPoint.exp(x);
            case "tanh" -> FixedPoint.tanh(x);
            case "abs" -> x == Integer.MIN_VALUE ? Integer.MAX_VALUE : Math.abs(x);
            case "min" -> Math.min(x, (int) value(c.arguments().get(1)));
            case "max" -> Math.max(x, (int) value(c.arguments().get(1)));
            default -> throw new IllegalStateException("Unknown function " + c.function());
        };
    }

    private double round(double v) {
        return single ? (float) v : v;
    }

    private void run(List<Stmt> statements) {
        for (Stmt s : statements) {
            if (s instanceof Assign a) {
                store(a.target(), value(a.value()));
            } else if (s instanceof Loop l) {
                double[] counter = memory.get(l.counter());
                int from = (int) value(l.from()), to = (int) value(l.to());
                for (int i = from; i < to; i++) {
                    counter[0] = i;
                    run(l.body());
                }
            } else if (s instanceof If i) {
                run(value(i.condition()) != 0 ? i.then() : i.otherwise());
            }
        }
    }

    private void store(Target target, double value) {
        if (target instanceof Var v)
            memory.get(v)[0] = v.integer ? value : round(value);
        else if (target instanceof Element e)
            memory.get(e.array())[(int) value(e.index())] = e.array().integer ? value : round(value);
        else
            outputs[(int) value(((Output) target).index())] = round(value);
    }

    private double value(Expr e) {
        if (e instanceof Num n)
            return n.integer() ? n.value() : fixed ? FixedPoint.raw(n.value()) : round(n.value());
        if (e instanceof Read r)
            return memory.get(r.variable())[0];
        if (e instanceof Element el)
            return memory.get(el.array())[(int) value(el.index())];
        if (e instanceof Input i)
            return inputs[(int) value(i.index())];
        if (e instanceof Select s)
            return value(s.condition()) != 0 ? value(s.whenTrue()) : value(s.whenFalse());
        if (e instanceof Binary b) {
            double x = value(b.left()), y = value(b.right());
            if (fixed)
                return fixedBinary(b, x, y);
            return switch (b.operator()) {
                case "+" -> round(x + y);
                case "-" -> round(x - y);
                case "*" -> round(x * y);
                case "/" -> round(x / y);
                case "<" -> x < y ? 1 : 0;
                case "<=" -> x <= y ? 1 : 0;
                case ">" -> x > y ? 1 : 0;
                case ">=" -> x >= y ? 1 : 0;
                case "==" -> x == y ? 1 : 0;
                case "&&" -> x != 0 && y != 0 ? 1 : 0;
                case "||" -> x != 0 || y != 0 ? 1 : 0;
                default -> throw new IllegalStateException("Unknown operator " + b.operator());
            };
        }
        Call c = (Call) e;
        if (fixed)
            return fixedCall(c);
        double x = value(c.arguments().get(0));
        return switch (c.function()) {
            case "exp" -> round(Math.exp(x));
            case "tanh" -> round(Math.tanh(x));
            case "abs" -> Math.abs(x);
            case "min" -> Math.min(x, value(c.arguments().get(1)));
            case "max" -> Math.max(x, value(c.arguments().get(1)));
            default -> throw new IllegalStateException("Unknown function " + c.function());
        };
    }
}
