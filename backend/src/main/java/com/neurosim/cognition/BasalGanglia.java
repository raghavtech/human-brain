package com.neurosim.cognition;

import com.neurosim.math.Linalg;

import java.util.Arrays;
import java.util.Random;

/**
 * Basal ganglia action selection — OpAL actor–critic (Collins & Frank 2014).
 * <pre>
 *   critic        δ = r − V,           V += α_c δ             (δ = phasic dopamine)
 *   D1 "Go"       G_a += α_G G_a δ
 *   D2 "NoGo"     N_a += α_N N_a (−δ)
 *   actor         Act_a = β_G G_a − β_N N_a,   β_G = 1 + k(DA−1),  β_N = 1 − k(DA−1)
 *   policy        P(a) = softmax(Act / T)
 * </pre>
 * High tonic DA emphasises learned benefits (Go) ⇒ risk-seeking; low DA emphasises costs (NoGo)
 * ⇒ risk-averse / apathetic — as in Parkinson's on/off medication.
 */
public class BasalGanglia {
    public final int nActions;
    public double v = 0;
    public final double[] go, nogo;
    public double alphaC = 0.1, alphaG = 0.1, alphaN = 0.1, k = 0.8;
    private final Random rng;

    public BasalGanglia(int nActions, long seed) {
        this.nActions = nActions;
        go = new double[nActions];
        nogo = new double[nActions];
        Arrays.fill(go, 1);
        Arrays.fill(nogo, 1);
        rng = new Random(seed);
    }

    public double[] policy(double dopamine, double temperature) {
        double bg = Math.max(0, 1 + k * (dopamine - 1)), bn = Math.max(0, 1 - k * (dopamine - 1));
        double[] act = new double[nActions];
        for (int a = 0; a < nActions; a++) act[a] = bg * go[a] - bn * nogo[a];
        return Linalg.softmax(act, temperature);
    }

    public int choose(double dopamine, double temperature) { return Linalg.sample(policy(dopamine, temperature), rng); }

    /**
     * Learn from outcome; returns the reward prediction error δ.
     * Tonic DA also biases *learning* (Frank, Seeberger & O'Reilly 2004, "by carrot or by stick"):
     * D1 learning from positive δ scales with DA, D2 learning from negative δ scales inversely.
     */
    public double learn(int a, double reward, double plasticity, double dopamine) {
        double delta = reward - v;
        v += alphaC * plasticity * delta;
        double d1 = alphaG * plasticity * (delta > 0 ? dopamine : 1);
        double d2 = alphaN * plasticity * (delta < 0 ? 1 / Math.max(dopamine, 0.1) : 1);
        go[a] = Math.max(0, go[a] + d1 * go[a] * delta);
        nogo[a] = Math.max(0, nogo[a] + d2 * nogo[a] * (-delta));
        return delta;
    }
}
