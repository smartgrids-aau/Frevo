package frevo.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * One evaluation as seen by a problem: where its random numbers come from and
 * where it may draw. During evolution nothing is recorded and drawing costs
 * (almost) nothing; in a replay every {@link #frame} becomes a picture.
 */
public final class Trial {

    /** All randomness of the simulation must come from here, so that runs can be repeated exactly. */
    public final Random random;

    private final boolean recording;
    private final List<Scene> frames = new ArrayList<>();
    private final Map<String, Double> notes = new LinkedHashMap<>();
    private double[] behavior;
    private double framesPerSecond = 25;

    /** A trial for evolution: nothing is recorded. */
    public Trial(long seed) {
        this(seed, false);
    }

    public Trial(long seed, boolean recording) {
        this.random = new Random(seed);
        this.recording = recording;
    }

    /** True in a replay. Use it to skip expensive drawing code during evolution. */
    public boolean recording() {
        return recording;
    }

    /**
     * Starts a new picture showing the given part of the world. x grows to the
     * right and y downwards, as on a screen.
     */
    public Scene frame(double left, double top, double right, double bottom) {
        if (!recording)
            return Scene.IGNORED;
        Scene scene = new Scene(left, top, right, bottom);
        frames.add(scene);
        return scene;
    }

    /** How fast a replay should be played. */
    public void framesPerSecond(double fps) {
        framesPerSecond = fps;
    }

    /** Records a number worth showing next to the result, e.g. "goals" or "steps survived". */
    public void note(String name, double value) {
        notes.put(name, value);
    }

    /**
     * Describes what the controller did (not how well), e.g. the final
     * position of a robot. Novelty-driven methods compare these vectors.
     */
    public void behavior(double... descriptor) {
        behavior = descriptor;
    }

    public List<Scene> frames() {
        return frames;
    }

    public Map<String, Double> notes() {
        return notes;
    }

    public double[] behavior() {
        return behavior;
    }

    public double framesPerSecond() {
        return framesPerSecond;
    }
}
