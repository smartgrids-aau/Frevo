package frevo.core;

import java.util.ArrayList;
import java.util.List;

/**
 * One picture of a replay, made of simple shapes in world coordinates. The
 * same scene is shown by the workbench in the browser and can be rendered to
 * an image, so problems need no GUI code.
 *
 * <p>Calls can be chained: {@code scene.color("#d33").circle(x, y, 2);}
 * Colours are CSS colours such as {@code "#3a7"} or {@code "#33aa77"}.
 */
public class Scene {

    /** Swallows all drawing; handed out while nothing is being recorded. */
    static final Scene IGNORED = new Scene(0, 0, 1, 1) {
        @Override
        void add(Object... shape) {
        }

        @Override
        public Scene caption(String text) {
            return this;
        }
    };

    private final double[] view;
    private final List<Object> shapes = new ArrayList<>();
    private String color = "#888";
    private String caption = "";

    Scene(double left, double top, double right, double bottom) {
        view = new double[] { left, top, right, bottom };
    }

    void add(Object... shape) {
        shapes.add(List.of(shape));
    }

    /** Sets the colour of the shapes that follow. */
    public Scene color(String css) {
        color = css;
        return this;
    }

    /** A filled circle. */
    public Scene circle(double x, double y, double radius) {
        add("c", x, y, radius, color);
        return this;
    }

    /** A filled rectangle given by its top-left corner and size. */
    public Scene rect(double x, double y, double width, double height) {
        add("r", x, y, width, height, color);
        return this;
    }

    /** A line of the given width. */
    public Scene line(double x1, double y1, double x2, double y2, double width) {
        add("l", x1, y1, x2, y2, width, color);
        return this;
    }

    /** A filled polygon; coordinates alternate x and y. */
    public Scene polygon(double... xy) {
        add("p", xy, color);
        return this;
    }

    /** Text centred at the given point. */
    public Scene text(double x, double y, double size, String text) {
        add("t", x, y, size, text, color);
        return this;
    }

    /** A line of text shown below the picture, e.g. the step counter. */
    public Scene caption(String text) {
        caption = text;
        return this;
    }

    /** The scene as JSON data: {"view": [...], "caption": "...", "shapes": [[kind, numbers..., colour], ...]}. */
    public Object save() {
        return Json.object("view", view, "caption", caption, "shapes", shapes);
    }

    public double[] view() {
        return view;
    }

    public String caption() {
        return caption;
    }

    public List<Object> shapes() {
        return shapes;
    }
}
