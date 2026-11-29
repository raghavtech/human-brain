package com.neurosim.cognition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Hippocampal episodic memory (Marr; McNaughton & Morris; Rolls):
 * <ul>
 *   <li><b>Dentate gyrus</b> — random expansion (n_in → 5·n_in) + k-winners-take-all (5% sparsity):
 *       <i>pattern separation</i>, so similar experiences get distinct codes.</li>
 *   <li><b>CA3</b> — recurrent auto-associative network, covariance rule
 *       W += (c − p)(c − p)ᵀ: <i>pattern completion</i> from partial cues.</li>
 *   <li><b>CA1 → entorhinal</b> — hetero-associative read-out back to cortical patterns.</li>
 * </ul>
 * Stress (cortisol) and sleep loss lower {@code efficacy}: fewer episodes are encoded and
 * codes are noisier, reproducing stress-induced memory impairment.
 * This is also the brain's native "RAG": a content-addressable store queried by the current thought.
 */
public class Hippocampus {
    public final int nIn, nDg, kDg;
    private final double[][] wDg;      // EC → DG
    private final double[][] wCa3;     // CA3 recurrent
    private final double[][] wOut;     // CA3/CA1 → EC
    private final double p;
    private final Random rng;
    private final List<boolean[]> episodes = new ArrayList<>();

    public Hippocampus(int nIn, long seed) {
        this.nIn = nIn;
        this.nDg = nIn * 5;
        this.kDg = Math.max(5, nDg / 20);
        this.p = (double) kDg / nDg;
        rng = new Random(seed);
        wDg = new double[nDg][nIn];
        for (double[] row : wDg) for (int j = 0; j < nIn; j++) row[j] = rng.nextGaussian();
        wCa3 = new double[nDg][nDg];
        wOut = new double[nIn][nDg];
    }

    /** k-winners-take-all: the k most driven units fire (lateral inhibition by interneurons). */
    static boolean[] kWta(double[] h, int k) {
        Integer[] idx = new Integer[h.length];
        for (int i = 0; i < h.length; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> Double.compare(h[b], h[a]));
        boolean[] out = new boolean[h.length];
        for (int i = 0; i < k; i++) out[idx[i]] = true;
        return out;
    }

    public boolean[] separate(boolean[] x) {
        double[] h = new double[nDg];
        for (int i = 0; i < nDg; i++) {
            double s = 0;
            for (int j = 0; j < nIn; j++) if (x[j]) s += wDg[i][j];
            h[i] = s;
        }
        return kWta(h, kDg);
    }

    /** Encode an episode. Returns true if stored (probability = efficacy). */
    public boolean encode(boolean[] x, double efficacy) {
        if (rng.nextDouble() > Math.min(1, efficacy)) return false;
        boolean[] c = separate(x);
        double flip = Math.max(0, 1 - efficacy) * 0.2;      // noisy encoding under stress
        for (int i = 0; i < nDg; i++) if (c[i] && rng.nextDouble() < flip) { c[i] = false; c[rng.nextInt(nDg)] = true; }
        for (int i = 0; i < nDg; i++) {                       // covariance rule (Hopfield/Tsodyks–Feigelman)
            double ci = (c[i] ? 1 : 0) - p;
            double[] row = wCa3[i];
            for (int j = 0; j < nDg; j++) if (i != j) row[j] += ci * ((c[j] ? 1 : 0) - p);
        }
        for (int a = 0; a < nIn; a++) {
            double xa = x[a] ? 1 : -0.1;
            for (int i = 0; i < nDg; i++) if (c[i]) wOut[a][i] += xa;
        }
        episodes.add(x.clone());
        return true;
    }

    /** Pattern completion from a partial cue. Returns reconstructed cortical pattern. */
    public boolean[] recall(boolean[] cue, double efficacy, int expectedActive) {
        boolean[] c0 = separate(cue), c = c0.clone();
        double noise = Math.max(0, 1 - efficacy) * 0.6;
        for (int it = 0; it < 6; it++) {
            double[] h = new double[nDg];
            double cueW = 3.0 * Math.pow(0.5, it);
            for (int i = 0; i < nDg; i++) {
                double s = 0;
                for (int j = 0; j < nDg; j++) if (c[j]) s += wCa3[i][j];
                h[i] = s / kDg + (c0[i] ? cueW : 0) + noise * rng.nextGaussian();
            }
            c = kWta(h, kDg);
        }
        double[] xo = new double[nIn];
        for (int a = 0; a < nIn; a++) {
            double s = 0;
            for (int i = 0; i < nDg; i++) if (c[i]) s += wOut[a][i];
            xo[a] = s;
        }
        return kWta(xo, expectedActive);
    }

    public int episodeCount() { return episodes.size(); }
    public List<boolean[]> episodes() { return episodes; }

    /** Sleep replay: sample stored episodes (for systems consolidation into cortex). */
    public List<boolean[]> replay(int count) {
        List<boolean[]> out = new ArrayList<>();
        for (int i = 0; i < count && !episodes.isEmpty(); i++) out.add(episodes.get(rng.nextInt(episodes.size())));
        return out;
    }

    public static double overlap(boolean[] a, boolean[] b) {
        int inter = 0, na = 0;
        for (int i = 0; i < a.length; i++) { if (a[i]) { na++; if (b[i]) inter++; } }
        return na == 0 ? 0 : (double) inter / na;
    }
}
