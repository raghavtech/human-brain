package com.neurosim.math;

import java.util.Arrays;

/**
 * Signal processing used to read out brain rhythms: FFT, Welch power spectrum,
 * band power, analytic signal (Hilbert), Kuramoto synchrony and correlation matrices.
 */
public final class Signal {
    private Signal() {}

    /** Canonical EEG bands (Hz). */
    public static final String[] BANDS = {"delta", "theta", "alpha", "beta", "gamma"};
    public static final double[][] BAND_EDGES = {{1, 4}, {4, 8}, {8, 13}, {13, 30}, {30, 80}};

    public static double mean(double[] x) {
        double s = 0;
        for (double v : x) s += v;
        return x.length == 0 ? 0 : s / x.length;
    }

    public static double std(double[] x) {
        double m = mean(x), s = 0;
        for (double v : x) s += (v - m) * (v - m);
        return x.length < 2 ? 0 : Math.sqrt(s / (x.length - 1));
    }

    /** In-place iterative radix-2 Cooley–Tukey FFT. Length must be a power of two. */
    public static void fft(double[] re, double[] im) {
        int n = re.length;
        if (Integer.bitCount(n) != 1) throw new IllegalArgumentException("FFT length must be power of 2");
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            double wr = Math.cos(ang), wi = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double cr = 1, ci = 0;
                for (int k = 0; k < len / 2; k++) {
                    int a = i + k, b = i + k + len / 2;
                    double xr = re[b] * cr - im[b] * ci, xi = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - xr; im[b] = im[a] - xi;
                    re[a] += xr; im[a] += xi;
                    double ncr = cr * wr - ci * wi;
                    ci = cr * wi + ci * wr;
                    cr = ncr;
                }
            }
        }
    }

    /** Inverse FFT (in place). */
    public static void ifft(double[] re, double[] im) {
        for (int i = 0; i < im.length; i++) im[i] = -im[i];
        fft(re, im);
        int n = re.length;
        for (int i = 0; i < n; i++) { re[i] /= n; im[i] = -im[i] / n; }
    }

    /** Result of a power spectral density estimate. */
    public record Psd(double[] freqs, double[] power) {}

    /**
     * Welch's method: average periodograms of 50%-overlapping Hann-windowed segments.
     * P(f) = (1/K) Σ_k |FFT(w · x_k)|² / (fs Σ w²)
     */
    public static Psd welch(double[] x, double fs, int nperseg) {
        int seg = Integer.highestOneBit(Math.max(8, Math.min(nperseg, x.length)));
        double[] win = new double[seg];
        double wss = 0;
        for (int i = 0; i < seg; i++) {
            win[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (seg - 1));
            wss += win[i] * win[i];
        }
        int nf = seg / 2 + 1, step = seg / 2, count = 0;
        double[] p = new double[nf];
        double m = mean(x);
        for (int start = 0; start + seg <= x.length; start += step) {
            double[] re = new double[seg], im = new double[seg];
            for (int i = 0; i < seg; i++) re[i] = (x[start + i] - m) * win[i];
            fft(re, im);
            for (int k = 0; k < nf; k++) {
                double pw = (re[k] * re[k] + im[k] * im[k]) / (fs * wss);
                p[k] += (k == 0 || k == nf - 1) ? pw : 2 * pw;
            }
            count++;
        }
        double[] f = new double[nf];
        for (int k = 0; k < nf; k++) {
            f[k] = k * fs / seg;
            if (count > 0) p[k] /= count;
        }
        return new Psd(f, p);
    }

    /** Integrated power within [lo, hi) Hz (rectangle rule). */
    public static double bandPower(Psd psd, double lo, double hi) {
        double s = 0, df = psd.freqs().length > 1 ? psd.freqs()[1] - psd.freqs()[0] : 1;
        for (int k = 0; k < psd.freqs().length; k++)
            if (psd.freqs()[k] >= lo && psd.freqs()[k] < hi) s += psd.power()[k] * df;
        return s;
    }

    /** Relative power in each canonical band (sums to ≤ 1 over 1–80 Hz). */
    public static double[] relativeBandPowers(double[] x, double fs) {
        Psd psd = welch(x, fs, (int) Math.min(x.length, fs * 2));
        double[] bp = new double[BANDS.length];
        double tot = 0;
        for (int b = 0; b < BANDS.length; b++) { bp[b] = bandPower(psd, BAND_EDGES[b][0], BAND_EDGES[b][1]); tot += bp[b]; }
        if (tot > 0) for (int b = 0; b < bp.length; b++) bp[b] /= tot;
        return bp;
    }

    /** Frequency of the largest spectral peak above minHz. */
    public static double peakFrequency(double[] x, double fs, double minHz) {
        Psd psd = welch(x, fs, (int) Math.min(x.length, fs * 2));
        double best = -1, bf = 0;
        for (int k = 0; k < psd.freqs().length; k++)
            if (psd.freqs()[k] >= minHz && psd.power()[k] > best) { best = psd.power()[k]; bf = psd.freqs()[k]; }
        return bf;
    }

    /** Instantaneous phase via the analytic signal (FFT Hilbert transform). */
    public static double[] phase(double[] x) {
        int n = Integer.highestOneBit(x.length);
        double[] re = Arrays.copyOf(x, n), im = new double[n];
        double m = mean(re);
        for (int i = 0; i < n; i++) re[i] -= m;
        fft(re, im);
        for (int k = 1; k < n / 2; k++) { re[k] *= 2; im[k] *= 2; }
        for (int k = n / 2 + 1; k < n; k++) { re[k] = 0; im[k] = 0; }
        ifft(re, im);
        double[] ph = new double[n];
        for (int i = 0; i < n; i++) ph[i] = Math.atan2(im[i], re[i]);
        return ph;
    }

    /** Kuramoto order parameter R = |(1/N) Σ_j e^{iθ_j}| averaged over time (0 = async, 1 = locked). */
    public static double kuramoto(double[][] signals) {
        double[][] ph = new double[signals.length][];
        for (int i = 0; i < signals.length; i++) ph[i] = phase(signals[i]);
        int t = ph[0].length;
        double r = 0;
        for (int k = 0; k < t; k++) {
            double c = 0, s = 0;
            for (double[] p : ph) { c += Math.cos(p[k]); s += Math.sin(p[k]); }
            r += Math.hypot(c, s) / ph.length;
        }
        return r / t;
    }

    /** Pearson correlation matrix — "functional connectivity". */
    public static double[][] correlationMatrix(double[][] x) {
        int n = x.length;
        double[][] c = new double[n][n];
        double[] m = new double[n], sd = new double[n];
        for (int i = 0; i < n; i++) { m[i] = mean(x[i]); sd[i] = std(x[i]); }
        for (int i = 0; i < n; i++)
            for (int j = i; j < n; j++) {
                double s = 0;
                int len = Math.min(x[i].length, x[j].length);
                for (int k = 0; k < len; k++) s += (x[i][k] - m[i]) * (x[j][k] - m[j]);
                double v = (sd[i] == 0 || sd[j] == 0 || len < 2) ? 0 : s / ((len - 1) * sd[i] * sd[j]);
                c[i][j] = c[j][i] = v;
            }
        return c;
    }

    /** Average-pool a series down to at most maxPoints (for transfer to the UI). */
    public static double[] downsample(double[] x, int maxPoints) {
        if (x.length <= maxPoints) return x.clone();
        double[] out = new double[maxPoints];
        double w = (double) x.length / maxPoints;
        for (int i = 0; i < maxPoints; i++) {
            int a = (int) (i * w), b = Math.max(a + 1, (int) ((i + 1) * w));
            double s = 0;
            for (int k = a; k < b; k++) s += x[k];
            out[i] = s / (b - a);
        }
        return out;
    }
}
