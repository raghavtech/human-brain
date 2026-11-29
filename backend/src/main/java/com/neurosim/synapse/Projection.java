package com.neurosim.synapse;

import java.util.Random;

/**
 * A synaptic projection pre → post (dense weights with a sparsity mask).
 *
 * <p>Transmission: each presynaptic spike injects W[pre][post] as a current pulse that
 * decays with the receptor's time constant (AMPA 5 ms, NMDA 100 ms, GABA_A 6 ms, GABA_B 150 ms).
 *
 * <p>Plasticity — pair-based STDP with exponential traces:
 * <pre>
 *   pre spike : W[pre][·]  −= A₋ · x_post      (post-before-pre ⇒ depression)
 *   post spike: W[·][post] += A₊ · x_pre       (pre-before-post ⇒ potentiation)
 * </pre>
 * With {@code threeFactor}, the STDP change goes into an eligibility trace e that is only
 * consolidated when dopamine arrives (Izhikevich 2007 — solves distal reward):
 * <pre>  de/dt = −e/τ_e + STDP,   dW/dt = η · DA · e</pre>
 */
public class Projection {
    public enum Receptor {
        AMPA(5, 1), NMDA(100, 1), GABA_A(6, -1), GABA_B(150, -1);
        public final double tau; public final int sign;
        Receptor(double tau, int sign) { this.tau = tau; this.sign = sign; }
    }

    public final int nPre, nPost;
    public final Receptor receptor;
    public final double[][] w;
    public final boolean[][] mask;
    public final double[] current;
    public double scale = 1.0;            // neuromodulatory scaling of efficacy

    public boolean plastic = false, threeFactor = false;
    public double aPlus = 0.01, aMinus = 0.012, tauPlus = 20, tauMinus = 20, wMax;
    public double tauElig = 1000, eta = 0.5;
    private final double[] xPre, xPost;
    private double[][] elig;

    public Projection(int nPre, int nPost, double p, double wMean, Receptor receptor, Random rng) {
        this.nPre = nPre; this.nPost = nPost; this.receptor = receptor;
        w = new double[nPre][nPost];
        mask = new boolean[nPre][nPost];
        for (int i = 0; i < nPre; i++)
            for (int j = 0; j < nPost; j++)
                if (rng.nextDouble() < p) { mask[i][j] = true; w[i][j] = wMean * 2 * rng.nextDouble(); }
        current = new double[nPost];
        xPre = new double[nPre];
        xPost = new double[nPost];
        wMax = wMean * 4;
    }

    public Projection enableStdp(boolean threeFactor) {
        plastic = true;
        this.threeFactor = threeFactor;
        if (threeFactor) elig = new double[nPre][nPost];
        return this;
    }

    /** Decay synaptic current and add new spikes. Returns signed current per post neuron. */
    public double[] propagate(boolean[] preSpikes, double dt) {
        double decay = Math.exp(-dt / receptor.tau);
        for (int j = 0; j < nPost; j++) current[j] *= decay;
        for (int i = 0; i < nPre; i++) {
            if (!preSpikes[i]) continue;
            double[] row = w[i];
            for (int j = 0; j < nPost; j++) current[j] += row[j] * scale * receptor.sign;
        }
        return current;
    }

    /** STDP update; dopamine is used only for three-factor learning. Returns mean |ΔW| applied. */
    public double learn(boolean[] pre, boolean[] post, double dt, double dopamine, double rateScale) {
        if (!plastic) return 0;
        double dp = Math.exp(-dt / tauPlus), dm = Math.exp(-dt / tauMinus);
        for (int i = 0; i < nPre; i++) { xPre[i] *= dp; if (pre[i]) xPre[i] += 1; }
        for (int j = 0; j < nPost; j++) { xPost[j] *= dm; if (post[j]) xPost[j] += 1; }
        double total = 0;
        if (threeFactor) {
            double de = Math.exp(-dt / tauElig);
            for (int i = 0; i < nPre; i++)
                for (int j = 0; j < nPost; j++) {
                    if (!mask[i][j]) continue;
                    double stdp = (post[j] ? aPlus * xPre[i] : 0) - (pre[i] ? aMinus * xPost[j] : 0);
                    elig[i][j] = elig[i][j] * de + stdp;
                    double dw = eta * dopamine * elig[i][j] * dt * rateScale / 1000.0;
                    w[i][j] = Math.max(0, Math.min(wMax, w[i][j] + dw));
                    total += Math.abs(dw);
                }
        } else {
            for (int j = 0; j < nPost; j++) {
                if (!post[j]) continue;
                for (int i = 0; i < nPre; i++)
                    if (mask[i][j]) { double dw = rateScale * aPlus * xPre[i]; w[i][j] = Math.min(wMax, w[i][j] + dw); total += dw; }
            }
            for (int i = 0; i < nPre; i++) {
                if (!pre[i]) continue;
                for (int j = 0; j < nPost; j++)
                    if (mask[i][j]) { double dw = rateScale * aMinus * xPost[j]; w[i][j] = Math.max(0, w[i][j] - dw); total += dw; }
            }
        }
        return total / Math.max(1, nPre * nPost);
    }

    public double meanWeight() {
        double s = 0; int c = 0;
        for (int i = 0; i < nPre; i++) for (int j = 0; j < nPost; j++) if (mask[i][j]) { s += w[i][j]; c++; }
        return c == 0 ? 0 : s / c;
    }
}
