package com.neurosim.math;

/** Minimal dense linear algebra (no external dependency). */
public final class Linalg {
    private Linalg() {}

    public static double[] matVec(double[][] a, double[] x) {
        double[] y = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            double s = 0;
            for (int j = 0; j < x.length; j++) s += a[i][j] * x[j];
            y[i] = s;
        }
        return y;
    }

    /** y = Aᵀ x */
    public static double[] matTVec(double[][] a, double[] x) {
        double[] y = new double[a[0].length];
        for (int i = 0; i < a.length; i++)
            for (int j = 0; j < y.length; j++) y[j] += a[i][j] * x[i];
        return y;
    }

    public static double dot(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }

    public static double norm(double[] a) { return Math.sqrt(dot(a, a)); }

    public static double[] sub(double[] a, double[] b) {
        double[] c = new double[a.length];
        for (int i = 0; i < a.length; i++) c[i] = a[i] - b[i];
        return c;
    }

    public static double cosine(double[] a, double[] b) {
        double na = norm(a), nb = norm(b);
        return na == 0 || nb == 0 ? 0 : dot(a, b) / (na * nb);
    }

    /** Solve A x = b by Gaussian elimination with partial pivoting. */
    public static double[] solve(double[][] a, double[] b) {
        int n = b.length;
        double[][] m = new double[n][n + 1];
        for (int i = 0; i < n; i++) { System.arraycopy(a[i], 0, m[i], 0, n); m[i][n] = b[i]; }
        for (int col = 0; col < n; col++) {
            int piv = col;
            for (int r = col + 1; r < n; r++) if (Math.abs(m[r][col]) > Math.abs(m[piv][col])) piv = r;
            double[] t = m[col]; m[col] = m[piv]; m[piv] = t;
            if (Math.abs(m[col][col]) < 1e-12) throw new ArithmeticException("singular matrix");
            for (int r = col + 1; r < n; r++) {
                double f = m[r][col] / m[col][col];
                for (int c = col; c <= n; c++) m[r][c] -= f * m[col][c];
            }
        }
        double[] x = new double[n];
        for (int i = n - 1; i >= 0; i--) {
            double s = m[i][n];
            for (int j = i + 1; j < n; j++) s -= m[i][j] * x[j];
            x[i] = s / m[i][i];
        }
        return x;
    }

    public static double sigmoid(double x) { return 1.0 / (1.0 + Math.exp(-x)); }

    public static double clip(double x, double lo, double hi) { return Math.max(lo, Math.min(hi, x)); }

    /** Numerically stable softmax with temperature. */
    public static double[] softmax(double[] x, double temperature) {
        double max = Double.NEGATIVE_INFINITY;
        for (double v : x) max = Math.max(max, v);
        double[] p = new double[x.length];
        double s = 0;
        for (int i = 0; i < x.length; i++) { p[i] = Math.exp((x[i] - max) / Math.max(temperature, 1e-6)); s += p[i]; }
        for (int i = 0; i < x.length; i++) p[i] /= s;
        return p;
    }

    /** Sample an index from a probability vector. */
    public static int sample(double[] p, java.util.Random rng) {
        double u = rng.nextDouble(), c = 0;
        for (int i = 0; i < p.length; i++) { c += p[i]; if (u < c) return i; }
        return p.length - 1;
    }
}
