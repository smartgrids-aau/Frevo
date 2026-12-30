package frevo.problems;

import frevo.core.Controller;
import frevo.core.Info;
import frevo.core.Param;
import frevo.core.Scene;
import frevo.core.SingleProblem;
import frevo.core.Trial;

@Info("Identical cells grow a picture by talking to their neighbours. The grid starts blank; each cell only sees its four neighbours "
        + "through a few signals and decides its own colour. The controller - the same in every cell - has to make "
        + "the grid arrange itself into a target pattern, like cells forming an organism.")
public class CellPattern extends SingleProblem {

    public enum Pattern {
        /** Three horizontal stripes. */
        STRIPES,
        /** A coloured border around a blank inside. */
        FRAME,
        /** A cross through the middle. */
        CROSS,
        /** A filled disc in the middle. */
        DISC,
        /** Left half one colour, right half the other, with a third colour as a band between them. */
        TRICOLOUR
    }

    @Param("The picture to grow.")
    public Pattern pattern = Pattern.STRIPES;

    @Param(value = "Side length of the square grid in cells.", min = 3)
    public int size = 12;

    @Param(value = "Signals a cell shows to its neighbours, besides its colour.", min = 0, max = 6)
    public int signals = 2;

    @Param(value = "Steps the grid has to arrange itself. The picture is judged over the last three.", min = 3)
    public int steps = 24;

    private static final String[] PALETTE = { "#f8fafc", "#dc2626", "#2563eb" };

    private int channels() {
        return 1 + signals; // colour plus signals
    }

    /** Own state, the states of the four neighbours, and for each side whether there is the border. */
    @Override
    public int inputs() {
        return 5 * channels() + 4;
    }

    @Override
    public int outputs() {
        return channels();
    }

    @Override
    public double maxFitness() {
        return 1.0;
    }

    /** Colour of the target at a cell: 0, 1 or 2. */
    int target(int x, int y) {
        double u = (x + 0.5) / size, v = (y + 0.5) / size;
        switch (pattern) {
            case STRIPES:
                return v < 1 / 3.0 || v > 2 / 3.0 ? 1 : 0;
            case FRAME:
                return x == 0 || y == 0 || x == size - 1 || y == size - 1 ? 1 : 0;
            case CROSS:
                return Math.abs(u - 0.5) < 0.12 || Math.abs(v - 0.5) < 0.12 ? 1 : 0;
            case DISC:
                return Math.hypot(u - 0.5, v - 0.5) < 0.3 ? 1 : 0;
            default:
                return u < 1 / 3.0 ? 1 : u > 2 / 3.0 ? 2 : 0;
        }
    }

    private int colours() {
        return pattern == Pattern.TRICOLOUR ? 3 : 2;
    }

    private int colourOf(double value) {
        return Math.min(colours() - 1, (int) (value * colours()));
    }

    @Override
    public double evaluate(Controller controller, Trial trial) {
        int c = channels();
        double[][][] state = new double[size][size][c], next = new double[size][size][c];
        Controller[][] cells = new Controller[size][size];
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
                cells[y][x] = controller.copy();

        int[][] offsets = { { 0, -1 }, { 1, 0 }, { 0, 1 }, { -1, 0 } };
        double matches = 0;
        for (int step = 0; step < steps; step++) {
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++) {
                    double[] in = new double[inputs()];
                    System.arraycopy(state[y][x], 0, in, 0, c);
                    for (int n = 0; n < 4; n++) {
                        int nx = x + offsets[n][0], ny = y + offsets[n][1];
                        if (nx < 0 || ny < 0 || nx >= size || ny >= size)
                            in[5 * c + n] = 1; // the border is the only landmark the cells have
                        else
                            System.arraycopy(state[ny][nx], 0, in, (n + 1) * c, c);
                    }
                    next[y][x] = cells[y][x].step(in);
                }
            double[][][] swap = state; // all cells switch at the same time
            state = next;
            next = swap;
            if (step >= steps - 3)
                matches += matching(state);
            if (trial.recording())
                draw(trial, state, step);
        }
        trial.framesPerSecond(4);
        return matches / 3 / (size * size);
    }

    private int matching(double[][][] state) {
        int count = 0;
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
                if (colourOf(state[y][x][0]) == target(x, y))
                    count++;
        return count;
    }

    private void draw(Trial trial, double[][][] state, int step) {
        Scene s = trial.frame(-0.5, -0.5, 2 * size + 1.5, size + 0.5);
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                s.color(PALETTE[colourOf(state[y][x][0])]).rect(x + 0.04, y + 0.04, 0.92, 0.92);
                s.color(PALETTE[target(x, y)]).rect(size + 1 + x + 0.04, y + 0.04, 0.92, 0.92);
            }
        s.caption("step " + (step + 1) + " of " + steps + "   grown: left, target: right   "
                + matching(state) + " of " + size * size + " cells match");
    }
}
