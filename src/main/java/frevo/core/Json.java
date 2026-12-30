package frevo.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A minimal JSON reader and writer, so that FREVO needs no library.
 *
 * <p>JSON values map to Java as: object → {@code Map<String, Object>}
 * (insertion-ordered), array → {@code List<Object>}, number → {@code Double},
 * string → {@code String}, true/false → {@code Boolean}, null → {@code null}.
 * When writing, any {@code Number}, {@code double[]}, {@code int[]},
 * {@code Map} and {@code Iterable} is accepted.
 */
public final class Json {

    private Json() {
    }

    // ----------------------------------------------------------------- write

    /** Compact JSON text of the given value. */
    public static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out, -1, 0);
        return out.toString();
    }

    /** Indented JSON text; arrays of plain numbers stay on one line. */
    public static String pretty(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out, 1, 0);
        return out.append('\n').toString();
    }

    private static void write(Object v, StringBuilder out, int indent, int depth) {
        if (v == null) {
            out.append("null");
        } else if (v instanceof String s) {
            quote(s, out);
        } else if (v instanceof Double || v instanceof Float) {
            number(((Number) v).doubleValue(), out);
        } else if (v instanceof Number || v instanceof Boolean) {
            out.append(v);
        } else if (v instanceof double[] a) {
            out.append('[');
            for (int i = 0; i < a.length; i++) {
                if (i > 0)
                    out.append(',');
                number(a[i], out);
            }
            out.append(']');
        } else if (v instanceof int[] a) {
            out.append('[');
            for (int i = 0; i < a.length; i++)
                out.append(i > 0 ? "," : "").append(a[i]);
            out.append(']');
        } else if (v instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                out.append("{}");
                return;
            }
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : map.entrySet()) {
                out.append(first ? "" : ",");
                newline(out, indent, depth + 1);
                quote(String.valueOf(e.getKey()), out);
                out.append(indent < 0 ? ":" : ": ");
                write(e.getValue(), out, indent, depth + 1);
                first = false;
            }
            newline(out, indent, depth);
            out.append('}');
        } else if (v instanceof Iterable<?> list) {
            boolean flat = true;
            for (Object o : list)
                flat &= o == null || o instanceof Number || o instanceof String || o instanceof Boolean;
            out.append('[');
            boolean first = true;
            for (Object o : list) {
                out.append(first ? "" : ",");
                if (!flat)
                    newline(out, indent, depth + 1);
                write(o, out, indent, depth + 1);
                first = false;
            }
            if (!flat && !first)
                newline(out, indent, depth);
            out.append(']');
        } else if (v instanceof Enum<?> e) {
            quote(e.name(), out);
        } else {
            throw new IllegalArgumentException("Cannot write " + v.getClass().getName() + " as JSON");
        }
    }

    private static void newline(StringBuilder out, int indent, int depth) {
        if (indent >= 0)
            out.append('\n').append(" ".repeat(indent * depth));
    }

    private static void number(double d, StringBuilder out) {
        if (Double.isNaN(d) || Double.isInfinite(d))
            out.append("null"); // JSON has no NaN or infinity
        else if (d == Math.rint(d) && Math.abs(d) < 1e15)
            out.append((long) d);
        else
            out.append(d);
    }

    private static void quote(String s, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20)
                        out.append(String.format("\\u%04x", (int) c));
                    else
                        out.append(c);
                }
            }
        }
        out.append('"');
    }

    // ------------------------------------------------------------------ read

    /** Parses JSON text. */
    public static Object read(String text) {
        Reader reader = new Reader(text);
        Object value = reader.value();
        reader.skipSpace();
        if (reader.pos < text.length())
            throw reader.error("unexpected text after the JSON value");
        return value;
    }

    private static final class Reader {
        final String s;
        int pos;

        Reader(String s) {
            this.s = s;
        }

        IllegalArgumentException error(String message) {
            return new IllegalArgumentException("JSON: " + message + " at position " + pos);
        }

        void skipSpace() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos)))
                pos++;
        }

        Object value() {
            skipSpace();
            if (pos >= s.length())
                throw error("unexpected end");
            char c = s.charAt(pos);
            if (c == '{')
                return object();
            if (c == '[')
                return array();
            if (c == '"')
                return string();
            if (s.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (s.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            if (s.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            int start = pos;
            while (pos < s.length() && "+-0123456789.eE".indexOf(s.charAt(pos)) >= 0)
                pos++;
            if (start == pos)
                throw error("unexpected character '" + c + "'");
            return Double.valueOf(s.substring(start, pos));
        }

        Map<String, Object> object() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++;
            skipSpace();
            if (s.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipSpace();
                String key = string();
                skipSpace();
                if (s.charAt(pos++) != ':')
                    throw error("':' expected");
                map.put(key, value());
                skipSpace();
                char c = s.charAt(pos++);
                if (c == '}')
                    return map;
                if (c != ',')
                    throw error("',' or '}' expected");
            }
        }

        List<Object> array() {
            List<Object> list = new ArrayList<>();
            pos++;
            skipSpace();
            if (s.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(value());
                skipSpace();
                char c = s.charAt(pos++);
                if (c == ']')
                    return list;
                if (c != ',')
                    throw error("',' or ']' expected");
            }
        }

        String string() {
            if (s.charAt(pos) != '"')
                throw error("string expected");
            StringBuilder out = new StringBuilder();
            pos++;
            while (true) {
                char c = s.charAt(pos++);
                if (c == '"')
                    return out.toString();
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                c = s.charAt(pos++);
                switch (c) {
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case 'b' -> out.append('\b');
                    case 'f' -> out.append('\f');
                    case 'u' -> {
                        out.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                        pos += 4;
                    }
                    default -> out.append(c);
                }
            }
        }
    }

    // --------------------------------------------------------------- helpers

    /** The value as a map; fails with a clear message otherwise. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object value) {
        if (value instanceof Map)
            return (Map<String, Object>) value;
        throw new IllegalArgumentException("JSON object expected but found " + value);
    }

    /** The value as a list; fails with a clear message otherwise. */
    @SuppressWarnings("unchecked")
    public static List<Object> list(Object value) {
        if (value instanceof List)
            return (List<Object>) value;
        throw new IllegalArgumentException("JSON array expected but found " + value);
    }

    /** A JSON array of numbers as a double array; null entries become NaN. */
    public static double[] doubles(Object value) {
        List<Object> list = list(value);
        double[] result = new double[list.size()];
        for (int i = 0; i < result.length; i++)
            result[i] = list.get(i) == null ? Double.NaN : ((Number) list.get(i)).doubleValue();
        return result;
    }

    /** A JSON array of numbers as an int array. */
    public static int[] ints(Object value) {
        List<Object> list = list(value);
        int[] result = new int[list.size()];
        for (int i = 0; i < result.length; i++)
            result[i] = ((Number) list.get(i)).intValue();
        return result;
    }

    public static double number(Object value) {
        return value == null ? Double.NaN : ((Number) value).doubleValue();
    }

    /** Builds an insertion-ordered map from alternating keys and values. */
    public static Map<String, Object> object(Object... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2)
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return map;
    }
}
