package frevo.core;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.jar.JarFile;

/**
 * The catalogue of components and the bridge between their {@link Param}
 * fields and text (experiment files, command line, workbench).
 *
 * <p>A component is any public, non-abstract class below the package
 * {@code frevo} that extends {@link Problem}, {@link Representation},
 * {@link Method} or {@link Ranking} and has a public no-argument
 * constructor. There is nothing to register: put the class on the class path
 * and it is found. Classes elsewhere can be used by their full name.
 */
public final class Components {

    private Components() {
    }

    /** The four kinds of components. */
    public enum Kind {
        PROBLEM(Problem.class), REPRESENTATION(Representation.class), METHOD(Method.class), RANKING(Ranking.class);

        public final Class<?> base;

        Kind(Class<?> base) {
            this.base = base;
        }

        /** "problem", "representation", ... as used in experiment files. */
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** One setting of a component. */
    public record Parameter(String name, String type, String doc, String defaultValue, double min, double max,
            List<String> choices, boolean fine) {

        /** The default for reading: 1.667 instead of 1.6666666666666667. */
        public String shownDefault() {
            return type.equals("double") && defaultValue.length() > 8
                    ? new java.math.BigDecimal(defaultValue).round(new java.math.MathContext(4)).toPlainString()
                    : defaultValue;
        }
    }

    /** A component as shown to the user. */
    public record Description(String name, Kind kind, Class<?> type, String doc, List<Parameter> parameters) {
    }

    private static List<Description> catalogue;

    /** All components found on the class path, sorted by kind and name. */
    public static synchronized List<Description> all() {
        if (catalogue == null) {
            List<Description> found = new ArrayList<>();
            for (String className : classNames("frevo")) {
                try {
                    Class<?> c = Class.forName(className, false, Components.class.getClassLoader());
                    if (kindOf(c) != null && isConcrete(c))
                        found.add(describe(c));
                } catch (ClassNotFoundException | LinkageError e) {
                    // not loadable, hence not a component
                }
            }
            found.sort(Comparator.comparing((Description d) -> d.kind()).thenComparing(Description::name));
            catalogue = List.copyOf(found);
        }
        return catalogue;
    }

    /**
     * The name that finds this component again: its simple name if it belongs to the catalogue, else its full class
     * name (components of your own, outside the frevo package).
     */
    public static String nameOf(Object component) {
        Class<?> type = component.getClass();
        for (Description d : all())
            if (d.type() == type)
                return d.name();
        return type.getName();
    }

    /** All components of one kind. */
    public static List<Description> all(Kind kind) {
        return all().stream().filter(d -> d.kind() == kind).toList();
    }

    /**
     * Finds a component by its name (case does not matter) or by its full
     * class name.
     */
    public static Description find(Kind kind, String name) {
        for (Description d : all(kind))
            if (d.name().equalsIgnoreCase(name) || d.type().getName().equals(name))
                return d;
        try {
            Class<?> c = Class.forName(name);
            if (kindOf(c) == kind && isConcrete(c))
                return describe(c);
        } catch (ClassNotFoundException e) {
            // fall through to the error below
        }
        List<String> known = all(kind).stream().map(Description::name).toList();
        throw new IllegalArgumentException("Unknown " + kind.key() + " '" + name + "'. Available: " + known);
    }

    /** Creates a component with default settings. */
    public static Object create(Kind kind, String name) {
        return newInstance(find(kind, name).type());
    }

    static Object newInstance(Class<?> type) {
        try {
            return type.getConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(type.getName() + " needs a public constructor without arguments", e);
        }
    }

    public static Kind kindOf(Class<?> c) {
        for (Kind k : Kind.values())
            if (k.base.isAssignableFrom(c))
                return k;
        return null;
    }

    private static boolean isConcrete(Class<?> c) {
        return Modifier.isPublic(c.getModifiers()) && !Modifier.isAbstract(c.getModifiers()) && !c.isInterface()
                && c.getEnclosingClass() == null;
    }

    /** Describes a component class: its documentation and its settings with their defaults. */
    public static Description describe(Class<?> type) {
        Object instance = newInstance(type);
        List<Parameter> parameters = new ArrayList<>();
        for (Field f : parameterFields(type)) {
            Param p = f.getAnnotation(Param.class);
            List<String> choices = new ArrayList<>();
            String typeName = f.getType().getSimpleName();
            if (f.getType().isEnum()) {
                for (Object constant : f.getType().getEnumConstants())
                    choices.add(((Enum<?>) constant).name());
                typeName = "choice";
            } else if (f.getType() == String.class) {
                typeName = "text";
            }
            parameters.add(new Parameter(f.getName(), typeName, p.value(), format(get(f, instance)), p.min(), p.max(),
                    List.copyOf(choices), p.fine()));
        }
        Info info = type.getAnnotation(Info.class);
        return new Description(type.getSimpleName(), kindOf(type), type, info == null ? "" : info.value(),
                List.copyOf(parameters));
    }

    /** The @Param fields of a class, those of its superclasses first. */
    private static List<Field> parameterFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        if (type.getSuperclass() != null)
            fields.addAll(parameterFields(type.getSuperclass()));
        for (Field f : type.getDeclaredFields())
            if (f.isAnnotationPresent(Param.class)) {
                if (!Modifier.isPublic(f.getModifiers()) || Modifier.isStatic(f.getModifiers()))
                    throw new IllegalStateException("@Param field " + type.getSimpleName() + "." + f.getName()
                            + " must be public and not static");
                fields.add(f);
            }
        return fields;
    }

    // -------------------------------------------------------------- settings

    /** Sets one setting from text, checking type and range. */
    public static void set(Object component, String name, String value) {
        for (Field f : parameterFields(component.getClass())) {
            if (!f.getName().equalsIgnoreCase(name))
                continue;
            Param p = f.getAnnotation(Param.class);
            Object parsed = parse(f, value.trim());
            if (parsed instanceof Number n && !(n.doubleValue() >= p.min() && n.doubleValue() <= p.max())) // also NaN
                throw new IllegalArgumentException(describeField(component, f) + " must be " + (Double.isInfinite(p.max())
                        ? Double.isInfinite(p.min()) ? "a number" : "at least " + format(p.min())
                        : Double.isInfinite(p.min()) ? "at most " + format(p.max())
                                : "between " + format(p.min()) + " and " + format(p.max())) + ", not " + value);
            try {
                f.set(component, parsed);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
            return;
        }
        List<String> known = parameterFields(component.getClass()).stream().map(Field::getName).toList();
        throw new IllegalArgumentException(component.getClass().getSimpleName() + " has no setting '" + name
                + "'. Available: " + known);
    }

    /** All settings of a component as text, in declaration order. */
    public static Map<String, String> settings(Object component) {
        Map<String, String> values = new LinkedHashMap<>();
        for (Field f : parameterFields(component.getClass()))
            values.put(f.getName(), format(get(f, component)));
        return values;
    }

    static void copySettings(Object from, Object to) {
        try {
            for (Field f : parameterFields(from.getClass()))
                f.set(to, f.get(from));
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object get(Field f, Object instance) {
        try {
            return f.get(instance);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String describeField(Object component, Field f) {
        return component.getClass().getSimpleName() + "." + f.getName();
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static Object parse(Field f, String text) {
        Class<?> t = f.getType();
        try {
            if (t == int.class)
                return Integer.parseInt(text);
            if (t == long.class)
                return Long.parseLong(text);
            if (t == double.class)
                return Double.parseDouble(text);
            if (t == boolean.class) {
                if (text.equalsIgnoreCase("true") || text.equalsIgnoreCase("yes"))
                    return true;
                if (text.equalsIgnoreCase("false") || text.equalsIgnoreCase("no"))
                    return false;
                throw new IllegalArgumentException();
            }
            if (t == String.class)
                return text;
            if (t.isEnum()) {
                for (Object constant : t.getEnumConstants())
                    if (((Enum) constant).name().equalsIgnoreCase(text))
                        return constant;
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException e) {
            String expected = t.isEnum() ? "one of " + List.of(t.getEnumConstants()) : "a value of type " + t.getSimpleName();
            throw new IllegalArgumentException(f.getDeclaringClass().getSimpleName() + "." + f.getName() + ": '" + text
                    + "' is not valid, expected " + expected);
        }
        throw new IllegalStateException("@Param type " + t.getSimpleName() + " is not supported (" + f + ")");
    }

    private static String format(Object value) {
        if (value instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1e15)
            return String.valueOf(d.longValue());
        return String.valueOf(value);
    }

    // ------------------------------------------------------- class discovery

    /** Names of all top-level classes below a package, from directories and jars on the class path. */
    private static List<String> classNames(String rootPackage) {
        List<String> names = new ArrayList<>();
        try {
            Enumeration<URL> roots = Components.class.getClassLoader().getResources(rootPackage.replace('.', '/'));
            while (roots.hasMoreElements()) {
                URL url = roots.nextElement();
                if ("file".equals(url.getProtocol())) {
                    collect(new File(url.toURI()), rootPackage, names);
                } else if ("jar".equals(url.getProtocol())) {
                    String path = url.getPath(); // file:/path/to.jar!/frevo
                    String jar = java.net.URLDecoder.decode(path.substring(5, path.indexOf('!')), "UTF-8");
                    try (JarFile file = new JarFile(jar)) {
                        file.stream().map(e -> e.getName())
                                .filter(n -> n.startsWith(rootPackage.replace('.', '/') + "/") && n.endsWith(".class"))
                                .forEach(n -> names.add(n.substring(0, n.length() - 6).replace('/', '.')));
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Cannot scan the class path for components", e);
        }
        names.removeIf(n -> n.contains("$"));
        return names;
    }

    private static void collect(File directory, String packageName, List<String> names) {
        File[] files = directory.listFiles();
        if (files == null)
            return;
        for (File f : files) {
            if (f.isDirectory())
                collect(f, packageName + "." + f.getName(), names);
            else if (f.getName().endsWith(".class"))
                names.add(packageName + "." + f.getName().substring(0, f.getName().length() - 6));
        }
    }
}
