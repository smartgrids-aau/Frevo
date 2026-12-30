package frevo.methods;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import frevo.core.Evolution;
import frevo.core.Info;
import frevo.core.Method;
import frevo.core.Param;
import frevo.core.Problem;
import frevo.core.Representation;
import frevo.core.VectorRepresentation;

@Info("Covariance matrix adaptation evolution strategy (Hansen & Ostermeier). Instead of mutating individuals it "
        + "keeps a bell-shaped cloud of candidates, moves it towards the better ones and learns its shape - "
        + "which genes should change together, and by how much. The standard method for tuning up to a few hundred "
        + "numbers; needs a representation with a fixed-length genome. For controllers with more than a few hundred "
        + "genes the separable variant learns one step size per gene instead of the whole covariance matrix, "
        + "which costs a little per generation instead of a lot.")
public class CMAES extends Method {

    @Param(value = "Candidates per generation; 0 chooses 4 + 3 ln(genes), the textbook minimum. "
            + "Larger populations search more broadly; 50 did better than the minimum on six problems.", min = 0)
    public int population = 50;

    @Param(value = "Initial step size, as a share of the weight range of the representation. 1 did better than "
            + "0.5 or 0.25 on six problems.", min = 0.001)
    public double stepSize = 1.0;

    @Param("Separable CMA-ES (Ros and Hansen): learns a step size for every gene but not which genes belong together. "
            + "Memory and time per generation grow with the number of genes, not with its square; the choice for "
            + "controllers with hundreds or thousands of genes. The full matrix is slow beyond about 300.")
    public boolean separable = false;

    @Override
    public String unsupported(Problem problem, Representation representation) {
        String reason = super.unsupported(problem, representation);
        if (reason == null && !(representation instanceof VectorRepresentation))
            reason = "CMAES adapts a vector of numbers, and " + representation.getClass().getSimpleName()
                    + " has a different kind of genome";
        return reason;
    }

    @Override
    public void run(Evolution evolution) {
        Random random = evolution.random();
        VectorRepresentation template = (VectorRepresentation) evolution.create();
        int n = template.genes().length;

        // Strategy parameters as recommended in Hansen's tutorial (2016).
        int lambda = population > 0 ? population : 4 + (int) Math.floor(3 * Math.log(n));
        int mu = lambda / 2;
        double[] w = new double[mu];
        double sum = 0, squares = 0;
        for (int i = 0; i < mu; i++) {
            w[i] = Math.log(mu + 0.5) - Math.log(i + 1);
            sum += w[i];
        }
        for (int i = 0; i < mu; i++) {
            w[i] /= sum;
            squares += w[i] * w[i];
        }
        double muEff = 1 / squares;
        double cc = (4 + muEff / n) / (n + 4 + 2 * muEff / n);
        double cs = (muEff + 2) / (n + muEff + 5);
        double c1 = 2 / ((n + 1.3) * (n + 1.3) + muEff);
        double cmu = Math.min(1 - c1, 2 * (muEff - 2 + 1 / muEff) / ((n + 2) * (n + 2) + muEff));
        if (separable) { // with only n numbers to learn instead of n(n+1)/2, the learning rates can be higher
            double faster = (n + 2) / 3.0;
            c1 = Math.min(c1 * faster, 0.5);
            cmu = Math.min(cmu * faster, 1 - c1);
        }
        double damping = 1 + 2 * Math.max(0, Math.sqrt((muEff - 1) / (n + 1)) - 1) + cs;
        double expectedLength = Math.sqrt(n) * (1 - 1.0 / (4 * n) + 1.0 / (21.0 * n * n));

        double[] mean = template.genes().clone(); // the centre of the cloud starts at a random genome
        double sigma = stepSize * template.range;
        // Covariance matrix and its eigenvectors; the separable variant has a diagonal only, kept in D2.
        double[][] C = separable ? null : identity(n), B = separable ? null : identity(n);
        double[] D = new double[n]; // square roots of its eigenvalues (separable: of the variances)
        double[] D2 = new double[n]; // the variances, separable only
        java.util.Arrays.fill(D, 1);
        java.util.Arrays.fill(D2, 1);
        double[] pathC = new double[n], pathS = new double[n];
        int eigenAge = 0;

        while (true) {
            // Sample: x = mean + sigma * B * D * z
            List<Representation> current = new ArrayList<>(lambda);
            double[][] steps = new double[lambda][]; // (x - mean) / sigma, kept for the update
            for (int k = 0; k < lambda; k++) {
                double[] z = new double[n];
                for (int i = 0; i < n; i++)
                    z[i] = D[i] * random.nextGaussian();
                double[] y = separable ? z : multiply(B, z);
                double[] x = new double[n];
                for (int i = 0; i < n; i++)
                    x[i] = mean[i] + sigma * y[i];
                VectorRepresentation candidate = (VectorRepresentation) template.copy();
                candidate.setGenes(x);
                current.add(candidate);
                steps[k] = y;
            }
            List<Representation> ranked = new ArrayList<>(current);
            evolution.evaluate(ranked);
            if (!evolution.next(ranked))
                return;

            int[] parent = new int[mu]; // which sample is the i-th best
            for (int i = 0; i < mu; i++)
                parent[i] = current.indexOf(ranked.get(i));

            // Move the mean towards the best mu candidates.
            double[] shift = new double[n];
            for (int i = 0; i < mu; i++) {
                double[] y = steps[parent[i]];
                for (int j = 0; j < n; j++)
                    shift[j] += w[i] * y[j];
            }
            for (int j = 0; j < n; j++)
                mean[j] += sigma * shift[j];

            // Evolution paths: where has the mean been heading lately?
            double[] whitened = separable ? divide(shift, D) // C^(-1/2) * shift
                    : multiply(B, divide(multiplyTransposed(B, shift), D));
            double norm = 0;
            for (int j = 0; j < n; j++) {
                pathS[j] = (1 - cs) * pathS[j] + Math.sqrt(cs * (2 - cs) * muEff) * whitened[j];
                norm += pathS[j] * pathS[j];
            }
            norm = Math.sqrt(norm);
            int g = evolution.generation();
            boolean steady = norm / Math.sqrt(1 - Math.pow(1 - cs, 2.0 * g)) / expectedLength < 1.4 + 2.0 / (n + 1);
            for (int j = 0; j < n; j++)
                pathC[j] = (1 - cc) * pathC[j] + (steady ? Math.sqrt(cc * (2 - cc) * muEff) * shift[j] : 0);

            // Covariance: remember successful directions (rank one) and successful steps (rank mu).
            double keep = 1 - c1 - cmu + (steady ? 0 : c1 * cc * (2 - cc));
            if (separable) {
                for (int a = 0; a < n; a++) {
                    double rankMu = 0;
                    for (int i = 0; i < mu; i++) {
                        double y = steps[parent[i]][a];
                        rankMu += w[i] * y * y;
                    }
                    D2[a] = keep * D2[a] + c1 * pathC[a] * pathC[a] + cmu * rankMu;
                    D[a] = Math.sqrt(Math.max(1e-20, D2[a]));
                }
            }
            for (int a = 0; separable ? false : a < n; a++)
                for (int b = 0; b <= a; b++) {
                    double rankMu = 0;
                    for (int i = 0; i < mu; i++) {
                        double[] y = steps[parent[i]];
                        rankMu += w[i] * y[a] * y[b];
                    }
                    C[a][b] = C[b][a] = keep * C[a][b] + c1 * pathC[a] * pathC[b] + cmu * rankMu;
                }

            // Step size: longer steps if the path is straighter than chance, shorter if it zigzags.
            sigma *= Math.exp(cs / damping * (norm / expectedLength - 1));
            sigma = Math.min(sigma, 10 * template.range);

            if (!separable && ++eigenAge >= Math.max(1, (int) (1 / ((c1 + cmu) * n * 10)))) { // decomposing is costly
                eigenAge = 0;
                decompose(C, B, D);
            }
        }
    }

    // ---------------------------------------------------------- linear algebra

    private static double[][] identity(int n) {
        double[][] m = new double[n][n];
        for (int i = 0; i < n; i++)
            m[i][i] = 1;
        return m;
    }

    private static double[] multiply(double[][] m, double[] v) {
        double[] r = new double[v.length];
        for (int i = 0; i < v.length; i++)
            for (int j = 0; j < v.length; j++)
                r[i] += m[i][j] * v[j];
        return r;
    }

    private static double[] multiplyTransposed(double[][] m, double[] v) {
        double[] r = new double[v.length];
        for (int i = 0; i < v.length; i++)
            for (int j = 0; j < v.length; j++)
                r[i] += m[j][i] * v[j];
        return r;
    }

    private static double[] divide(double[] v, double[] d) {
        double[] r = new double[v.length];
        for (int i = 0; i < v.length; i++)
            r[i] = v[i] / d[i];
        return r;
    }

    /**
     * Eigendecomposition of a symmetric matrix by Jacobi rotations:
     * C = B * diag(D^2) * B^T. Fills B with the eigenvectors (as columns) and
     * D with the square roots of the eigenvalues.
     */
    static void decompose(double[][] C, double[][] B, double[] D) {
        int n = D.length;
        double[][] a = new double[n][];
        for (int i = 0; i < n; i++) {
            a[i] = C[i].clone();
            java.util.Arrays.fill(B[i], 0);
            B[i][i] = 1;
        }
        for (int sweep = 0; sweep < 50; sweep++) {
            double off = 0;
            for (int p = 0; p < n; p++)
                for (int q = p + 1; q < n; q++)
                    off += a[p][q] * a[p][q];
            if (off < 1e-22)
                break;
            for (int p = 0; p < n; p++)
                for (int q = p + 1; q < n; q++) {
                    if (Math.abs(a[p][q]) < 1e-300)
                        continue;
                    double theta = (a[q][q] - a[p][p]) / (2 * a[p][q]);
                    double t = Math.signum(theta) / (Math.abs(theta) + Math.sqrt(theta * theta + 1));
                    if (theta == 0)
                        t = 1;
                    double c = 1 / Math.sqrt(t * t + 1), s = t * c;
                    for (int k = 0; k < n; k++) { // rotate columns p and q
                        double akp = a[k][p], akq = a[k][q];
                        a[k][p] = c * akp - s * akq;
                        a[k][q] = s * akp + c * akq;
                    }
                    for (int k = 0; k < n; k++) { // rotate rows p and q
                        double apk = a[p][k], aqk = a[q][k];
                        a[p][k] = c * apk - s * aqk;
                        a[q][k] = s * apk + c * aqk;
                    }
                    for (int k = 0; k < n; k++) {
                        double bkp = B[k][p], bkq = B[k][q];
                        B[k][p] = c * bkp - s * bkq;
                        B[k][q] = s * bkp + c * bkq;
                    }
                }
        }
        for (int i = 0; i < n; i++)
            D[i] = Math.sqrt(Math.max(1e-20, a[i][i]));
    }
}
