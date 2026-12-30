package frevo.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import frevo.report.Summary.Group;

/**
 * The two charts of a report as stand-alone SVG: how the best fitness grew
 * over the generations, and how the final results of the runs are spread.
 * Colours follow the variant (the same in both charts), light and dark mode
 * are both defined, and every mark carries its value as a tooltip.
 */
public final class Charts {

    private Charts() {
    }

    /** At most this many variants are drawn; a ninth colour could not be told apart reliably. */
    public static final int MAX_SERIES = 8;

    private static final String[] LIGHT = { "#2a78d6", "#eb6834", "#1baf7a", "#eda100", "#e87ba4", "#008300",
            "#6250d6", "#e34948" };
    private static final String[] DARK = { "#3987e5", "#d95926", "#199e70", "#c98500", "#d55181", "#0ca30c",
            "#9085e9", "#e66767" };

    private static final int WIDTH = 760, LEFT = 64, RIGHT = 150, TOP = 46, BOTTOM = 40;

    private static String open(int height, int series) {
        StringBuilder style = new StringBuilder();
        style.append("svg{--surface:#fcfcfb;--ink:#0b0b0b;--ink2:#52514e;--muted:#898781;--grid:#e1e0d9;--axis:#c3c2b7;");
        for (int i = 0; i < series; i++)
            style.append("--s").append(i).append(':').append(LIGHT[i]).append(';');
        style.append("}@media(prefers-color-scheme:dark){svg{--surface:#1a1a19;--ink:#f0efec;--ink2:#c3c2b7;"
                + "--grid:#2c2c2a;--axis:#383835;");
        for (int i = 0; i < series; i++)
            style.append("--s").append(i).append(':').append(DARK[i]).append(';');
        style.append("}}text{font:12px system-ui,-apple-system,'Segoe UI',sans-serif;fill:var(--ink2)}"
                + ".tick{fill:var(--muted);font-variant-numeric:tabular-nums}.title{fill:var(--ink);font-weight:600}"
                + ".grid{stroke:var(--grid);stroke-width:1}.axis{stroke:var(--axis);stroke-width:1}");
        return String.format(Locale.ROOT,
                "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 %d %d\" width=\"%d\" height=\"%d\" role=\"img\">"
                        + "<style>%s</style><rect width=\"100%%\" height=\"100%%\" fill=\"var(--surface)\"/>\n",
                WIDTH, height, WIDTH, height, style);
    }

    /** Round tick values that cover low..high. */
    static double[] ticks(double low, double high, int about) {
        if (high <= low)
            high = low + (low == 0 ? 1 : Math.abs(low) * 0.1);
        double raw = (high - low) / about, magnitude = Math.pow(10, Math.floor(Math.log10(raw)));
        double step = magnitude * (raw / magnitude < 1.5 ? 1 : raw / magnitude < 3.5 ? 2 : raw / magnitude < 7.5 ? 5 : 10);
        List<Double> values = new ArrayList<>();
        for (double v = Math.floor(low / step) * step; v <= high + step * 1e-9; v += step)
            if (v >= low - step * 1e-9)
                values.add(Math.abs(v) < step * 1e-9 ? 0 : v);
        return values.stream().mapToDouble(Double::doubleValue).toArray();
    }

    /** Tick labels with just the decimals the step between ticks needs. */
    private static String[] labels(double[] ticks) {
        double step = ticks.length > 1 ? ticks[1] - ticks[0] : 1;
        int decimals = (int) Math.max(0, Math.min(8, Math.ceil(-Math.log10(step) - 1e-9)));
        String[] text = new String[ticks.length];
        for (int i = 0; i < ticks.length; i++)
            text[i] = String.format(Locale.ROOT, "%,." + decimals + "f", ticks[i]);
        return text;
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Legend: a line key and the name for each variant, wrapped into rows. Returns the y below the last row. */
    private static int legend(StringBuilder svg, List<Group> groups, int y) {
        int x = LEFT;
        for (int i = 0; i < groups.size(); i++) {
            String name = groups.get(i).label;
            int width = 22 + 7 * name.length() + 18;
            if (x + width > WIDTH - 8 && x > LEFT) {
                x = LEFT;
                y += 18;
            }
            svg.append(String.format(Locale.ROOT,
                    "<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\" stroke=\"var(--s%d)\" stroke-width=\"2\" stroke-linecap=\"round\"/>"
                            + "<text x=\"%d\" y=\"%d\">%s</text>\n",
                    x, y - 4, x + 16, y - 4, i, x + 22, y, escape(name)));
            x += width;
        }
        return y + 14;
    }

    /**
     * Mean best fitness per generation for each variant, with a band of one
     * standard deviation.
     */
    public static String convergence(List<Group> all, String title) {
        List<Group> groups = all.subList(0, Math.min(MAX_SERIES, all.size()));
        StringBuilder head = new StringBuilder();
        head.append(String.format("<text class=\"title\" x=\"%d\" y=\"18\">%s</text>\n", LEFT, escape(title)));
        final int top = groups.size() > 1 ? legend(head, groups, 38) : 30;
        int plotW = WIDTH - LEFT - RIGHT, plotH = 290, height = top + plotH + BOTTOM;
        int generations = 1;
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (Group g : groups) {
            generations = Math.max(generations, g.meanCurve.length);
            for (int i = 0; i < g.meanCurve.length; i++) {
                low = Math.min(low, g.minCurve[i]);
                high = Math.max(high, g.maxCurve[i]);
            }
        }
        double[] yTicks = ticks(low, high, 5);
        low = Math.min(low, yTicks[0]);
        high = Math.max(high, yTicks[yTicks.length - 1]);
        final double lo = low, hi = high;
        final int last = Math.max(1, generations - 1);

        StringBuilder svg = new StringBuilder(open(height, groups.size())).append(head);
        final int TOP = top;
        String[] yLabels = labels(yTicks);
        for (int i = 0; i < yTicks.length; i++) {
            double y = TOP + plotH - (yTicks[i] - lo) / (hi - lo) * plotH;
            svg.append(String.format(Locale.ROOT,
                    "<line class=\"grid\" x1=\"%d\" y1=\"%.1f\" x2=\"%d\" y2=\"%.1f\"/><text class=\"tick\" x=\"%d\" y=\"%.1f\" text-anchor=\"end\">%s</text>\n",
                    LEFT, y, LEFT + plotW, y, LEFT - 8, y + 4, yLabels[i]));
        }
        double[] xTicks = ticks(0, last, 6);
        String[] xLabels = labels(xTicks);
        for (int i = 0; i < xTicks.length; i++) {
            if (xTicks[i] > last)
                continue;
            double x = LEFT + xTicks[i] / last * plotW;
            svg.append(String.format(Locale.ROOT,
                    "<text class=\"tick\" x=\"%.1f\" y=\"%d\" text-anchor=\"middle\">%s</text>\n", x, TOP + plotH + 18,
                    xLabels[i]));
        }
        svg.append(String.format("<line class=\"axis\" x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%d\"/>\n", LEFT, TOP + plotH,
                LEFT + plotW, TOP + plotH));
        svg.append(String.format("<text x=\"%d\" y=\"%d\" text-anchor=\"middle\">generation</text>\n", LEFT + plotW / 2,
                height - 6));

        double[] endY = new double[groups.size()];
        for (int s = 0; s < groups.size(); s++) {
            Group g = groups.get(s);
            StringBuilder upper = new StringBuilder(), lower = new StringBuilder(), line = new StringBuilder();
            int step = Math.max(1, generations / 400); // a run of thousands of generations needs no more points than pixels
            for (int i = 0; i < generations; i = i == generations - 1 ? generations : Math.min(i + step, generations - 1)) {
                int k = Math.min(i, g.meanCurve.length - 1);
                double x = LEFT + (double) i / last * plotW;
                double y = TOP + plotH - (g.meanCurve[k] - lo) / (hi - lo) * plotH;
                // One standard deviation around the mean, but never beyond what a run actually reached.
                double above = Math.min(g.meanCurve[k] + g.deviationCurve[k], g.maxCurve[k]);
                double below = Math.max(g.meanCurve[k] - g.deviationCurve[k], g.minCurve[k]);
                line.append(String.format(Locale.ROOT, "%s%.1f,%.1f", i == 0 ? "M" : "L", x, y));
                upper.append(String.format(Locale.ROOT, "%s%.1f,%.1f", i == 0 ? "M" : "L", x, TOP + plotH
                        - (above - lo) / (hi - lo) * plotH));
                lower.insert(0, String.format(Locale.ROOT, "L%.1f,%.1f", x, TOP + plotH - (below - lo) / (hi - lo)
                        * plotH));
                endY[s] = y;
            }
            svg.append(String.format("<path d=\"%s%sZ\" fill=\"var(--s%d)\" fill-opacity=\"0.1\"/>\n", upper, lower, s));
            svg.append(String.format(Locale.ROOT,
                    "<path d=\"%s\" fill=\"none\" stroke=\"var(--s%d)\" stroke-width=\"2\" stroke-linejoin=\"round\" stroke-linecap=\"round\">"
                            + "<title>%s: %s after %d generations (mean of %d runs, deviation %s)</title></path>\n",
                    line, s, escape(g.label), Summary.number(g.mean), generations, g.runs.size(), Summary.number(
                            g.deviation)));
            svg.append(String.format(Locale.ROOT,
                    "<circle cx=\"%d\" cy=\"%.1f\" r=\"4\" fill=\"var(--s%d)\" stroke=\"var(--surface)\" stroke-width=\"2\"/>\n",
                    LEFT + plotW, endY[s], s));
        }
        // Name the lines at their ends when there are few and the ends are apart; the legend covers the rest.
        boolean apart = groups.size() <= 4;
        for (int a = 0; a < groups.size() && apart; a++)
            for (int b = a + 1; b < groups.size(); b++)
                apart &= Math.abs(endY[a] - endY[b]) >= 14;
        if (apart)
            for (int s = 0; s < groups.size(); s++)
                svg.append(String.format(Locale.ROOT, "<text x=\"%d\" y=\"%.1f\">%s</text>\n", LEFT + plotW + 10,
                        endY[s] + 4, escape(shorten(groups.get(s).label, 20))));
        return svg.append("</svg>\n").toString();
    }

    /** The final best fitness of every run as a dot, one row per variant, with the mean marked. */
    public static String finals(List<Group> all, String title) {
        List<Group> groups = all.subList(0, Math.min(MAX_SERIES, all.size()));
        int row = 44, names = 200, height = TOP + groups.size() * row + BOTTOM;
        int plotW = WIDTH - names - 40;
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (Group g : groups) {
            low = Math.min(low, g.min);
            high = Math.max(high, g.max);
        }
        double[] xTicks = ticks(low, high, 6);
        low = Math.min(low, xTicks[0]);
        high = Math.max(high, xTicks[xTicks.length - 1]);

        StringBuilder svg = new StringBuilder(open(height, groups.size()));
        svg.append(String.format("<text class=\"title\" x=\"16\" y=\"18\">%s</text>\n", escape(title)));
        svg.append("<text x=\"16\" y=\"36\">one dot per run; the bar marks the mean</text>\n");
        String[] xLabels = labels(xTicks);
        for (int i = 0; i < xTicks.length; i++) {
            double x = names + (xTicks[i] - low) / (high - low) * plotW;
            svg.append(String.format(Locale.ROOT,
                    "<line class=\"grid\" x1=\"%.1f\" y1=\"%d\" x2=\"%.1f\" y2=\"%d\"/><text class=\"tick\" x=\"%.1f\" y=\"%d\" text-anchor=\"middle\">%s</text>\n",
                    x, TOP, x, TOP + groups.size() * row, x, TOP + groups.size() * row + 18, xLabels[i]));
        }
        for (int s = 0; s < groups.size(); s++) {
            Group g = groups.get(s);
            double y = TOP + s * row + row / 2.0;
            svg.append(String.format(Locale.ROOT, "<text x=\"%d\" y=\"%.1f\" text-anchor=\"end\">%s</text>\n",
                    names - 14, y + 4, escape(shorten(g.label, 26))));
            double meanX = names + (g.mean - low) / (high - low) * plotW;
            svg.append(String.format(Locale.ROOT,
                    "<line x1=\"%.1f\" y1=\"%.1f\" x2=\"%.1f\" y2=\"%.1f\" stroke=\"var(--ink)\" stroke-width=\"2\" stroke-linecap=\"round\">"
                            + "<title>%s: mean %s</title></line>\n",
                    meanX, y - 11, meanX, y + 11, escape(g.label), Summary.number(g.mean)));
            // Dots that would cover each other are stacked, so ten equal results look like ten.
            List<double[]> placed = new ArrayList<>();
            for (int r = 0; r < g.finals.length; r++) {
                double x = names + (g.finals[r] - low) / (high - low) * plotW;
                double dy = 0;
                for (int level = 0; level < 9; level++) {
                    dy = (level + 1) / 2 * 5.5 * (level % 2 == 0 ? 1 : -1);
                    boolean free = true;
                    for (double[] p : placed)
                        free &= Math.hypot(p[0] - x, p[1] - dy) >= 7;
                    if (free)
                        break;
                }
                placed.add(new double[] { x, dy });
                svg.append(String.format(Locale.ROOT,
                        "<circle cx=\"%.1f\" cy=\"%.1f\" r=\"4\" fill=\"var(--s%d)\" stroke=\"var(--surface)\" stroke-width=\"1.5\">"
                                + "<title>%s, run %d: %s</title></circle>\n",
                        x, y + dy, s, escape(g.label), g.runs.get(r).run(), Summary.number(g.finals[r])));
            }
        }
        return svg.append("</svg>\n").toString();
    }

    private static String shorten(String s, int length) {
        return s.length() <= length ? s : s.substring(0, length - 1) + "…";
    }
}
