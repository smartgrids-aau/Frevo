package frevo.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import frevo.core.Components.Kind;

/**
 * Several experiments written as one. Wherever an experiment file lists
 * alternatives separated by {@code |}, every combination is run:
 *
 * <pre>
 * problem               = CartPole
 * representation        = FeedForwardNet | RecurrentNet | SpikingNet
 * method                = GA | CellularEA
 * RecurrentNet.hidden   = 3          # applies whenever RecurrentNet is used
 * runs                  = 10
 * </pre>
 *
 * gives six variants, named {@code FeedForwardNet+GA}, {@code RecurrentNet+GA}
 * and so on. A setting that belongs to one particular component is written
 * with the component's name in front, as in the fourth line.
 */
public final class Sweep {

    /** One combination: its name and the experiment to run. */
    public record Variant(String label, Experiment experiment) {
    }

    private Sweep() {
    }

    /**
     * Expands experiment text into its variants. Text without alternatives
     * gives one variant with an empty label.
     *
     * @param name      name of the experiment unless the text sets one
     * @param overrides further {@code key=value} entries that take precedence, e.g. from the command line
     */
    public static List<Variant> parse(String text, String name, List<String> overrides) {
        Map<String, String> entries = new LinkedHashMap<>();
        int lineNumber = 0;
        for (String line : text.split("\n")) {
            lineNumber++;
            int comment = line.indexOf('#');
            line = (comment >= 0 ? line.substring(0, comment) : line).trim();
            if (line.isEmpty())
                continue;
            int equals = line.indexOf('=');
            if (equals < 0)
                throw new IllegalArgumentException("line " + lineNumber + ": expected 'key = value'");
            put(entries, line.substring(0, equals).trim(), line.substring(equals + 1).trim());
        }
        for (String o : overrides)
            put(entries, o.substring(0, o.indexOf('=')).trim(), o.substring(o.indexOf('=') + 1).trim());

        List<String> swept = new ArrayList<>();
        int combinations = 1;
        for (Map.Entry<String, String> e : entries.entrySet())
            if (e.getValue().contains("|")) {
                swept.add(e.getKey());
                combinations *= e.getValue().split("\\|").length;
            }

        List<Variant> variants = new ArrayList<>();
        for (int c = 0; c < combinations; c++) {
            Map<String, String> chosen = new LinkedHashMap<>(entries);
            StringBuilder label = new StringBuilder();
            int rest = c;
            for (int i = swept.size() - 1; i >= 0; i--) { // the last alternative list varies fastest
                String[] alternatives = entries.get(swept.get(i)).split("\\|");
                String value = alternatives[rest % alternatives.length].trim();
                rest /= alternatives.length;
                chosen.put(swept.get(i), value);
                String key = swept.get(i);
                String part = kind(key) != null && !key.contains(".") ? value
                        : key.substring(key.lastIndexOf('.') + 1) + "=" + value;
                label.insert(0, part + (label.length() > 0 ? "+" : ""));
            }
            variants.add(new Variant(label.toString(), build(chosen, name)));
        }
        return variants;
    }

    private static void put(Map<String, String> entries, String key, String value) {
        entries.remove(key); // a later entry also moves to the end, so it is applied last
        entries.put(key, value);
    }

    private static Experiment build(Map<String, String> entries, String name) {
        Experiment e = new Experiment();
        e.name = name;
        Map<String, String> byComponent = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            String key = entry.getKey();
            String head = key.contains(".") ? key.substring(0, key.indexOf('.')) : key;
            if (kind(head) != null || List.of("name", "runs", "seed", "threads", "budget").contains(head.toLowerCase()))
                e.set(key, entry.getValue());
            else if (key.contains("."))
                byComponent.put(key, entry.getValue());
            else
                e.set(key, entry.getValue()); // lets Experiment report the unknown key
        }
        // Settings addressed to a component by name apply where that component is in use.
        for (Map.Entry<String, String> entry : byComponent.entrySet()) {
            String component = entry.getKey().substring(0, entry.getKey().indexOf('.'));
            String setting = entry.getKey().substring(entry.getKey().indexOf('.') + 1);
            boolean known = false;
            for (Kind k : Kind.values()) {
                for (Components.Description d : Components.all(k))
                    known |= d.name().equalsIgnoreCase(component);
                if (component.equalsIgnoreCase(e.componentName(k)))
                    e.set(k.key() + "." + setting, entry.getValue());
            }
            if (!known)
                throw new IllegalArgumentException("'" + entry.getKey() + "': there is no component named "
                        + component + " (settings are written <part>.<setting> or <Component>.<setting>)");
        }
        return e;
    }

    private static Kind kind(String key) {
        String head = key.contains(".") ? key.substring(0, key.indexOf('.')) : key;
        for (Kind k : Kind.values())
            if (k.key().equalsIgnoreCase(head))
                return k;
        return null;
    }
}
