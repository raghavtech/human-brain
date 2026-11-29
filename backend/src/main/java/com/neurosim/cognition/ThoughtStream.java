package com.neurosim.cognition;

import com.neurosim.math.Linalg;
import com.neurosim.neuromod.Effects;

import java.util.Random;

/**
 * Thought formation as latching attractor dynamics + global-workspace ignition.
 *
 * <p>Each concept k is a cortical assembly with activity m_k ∈ [0,1] and slow adaptation θ_k
 * (spike-frequency adaptation / synaptic depression):
 * <pre>
 *   h_k  = g·( w_s m_k + w_a Σ_j A'_kj m_j − w_i Σ_{j≠k} m_j − θ_k + b + I_k ) − x₀
 *   τ_m dm_k/dt = −m_k + σ(β h_k) + σ_noise ξ_k(t)
 *   τ_a dθ_k/dt = −θ_k + α·adapt·m_k
 * </pre>
 * Global inhibition makes one assembly win; adaptation makes it tire; the most associated assembly —
 * biased by senses, goals, memories and emotion — takes over. The result is a *stream of thought*
 * (Treves' latching dynamics). When the winner exceeds the ignition threshold it becomes the
 * conscious content broadcast to the rest of the brain (Dehaene's global neuronal workspace).
 *
 * <p>Chemistry enters through {@link Effects}: gain (NE/ACh), noise (adenosine, 5-HT2A),
 * adaptation (5-HT ⇒ low serotonin makes thoughts "sticky"), association flattening (psychedelics),
 * global inhibition (GABA tone).
 */
public class ThoughtStream {
    public static final double IGNITION = 0.7;

    private final ConceptWorld world;
    private final double[] m, theta;
    private final Random rng;

    public double tauM = 0.05, tauA = 1.2;          // seconds
    public double wSelf = 1.0, wAssoc = 0.6, wInh = 2.0, wPool = 0.03, x0 = 0.5, beta = 8, alpha = 1.5, tonic = 0.55;

    public ThoughtStream(ConceptWorld world, long seed) {
        this.world = world;
        int n = world.size();
        m = new double[n];
        theta = new double[n];
        rng = new Random(seed);
        for (int k = 0; k < n; k++) m[k] = 0.05 * rng.nextDouble();
    }

    /** Advance one step. input = external/top-down bias per concept. Returns index of conscious content or −1. */
    public int step(double dt, double[] input, Effects fx) {
        int n = m.length;
        double total = 0, meanA = 0;
        int top = -1;
        double first = -1, second = -1;                 // two largest activities (for max-based competition)
        for (int k = 0; k < n; k++) {
            total += m[k];
            if (m[k] > first) { second = first; first = m[k]; top = k; }
            else if (m[k] > second) second = m[k];
        }
        double flat = fx.associationFlattening();
        if (flat > 0) {
            for (double[] row : world.assoc) for (double a : row) meanA += a;
            meanA /= (double) n * n;
        }
        double gain = fx.corticalGain() * fx.excitation();
        double inh = wInh * fx.inhibition();
        double noise = fx.neuralNoise() * 2.5;
        double[] next = new double[n];
        for (int k = 0; k < n; k++) {
            double assocIn = 0;
            for (int j = 0; j < n; j++) {
                if (j == k) continue;
                double a = (1 - flat) * world.assoc[k][j] + flat * meanA;
                assocIn += a * m[j];
            }
            // lateral inhibition from the strongest rival (soft WTA via PV basket cells) + weak pooled inhibition
            double rival = (k == top) ? second : first;
            double lateral = inh * rival + wPool * fx.inhibition() * (total - m[k]);
            double h = gain * (wSelf * m[k] + wAssoc * assocIn) - lateral - theta[k] + tonic + input[k] - x0;
            next[k] = m[k] + dt / tauM * (-m[k] + Linalg.sigmoid(beta * h)) + noise * Math.sqrt(dt) * rng.nextGaussian();
            next[k] = Linalg.clip(next[k], 0, 1);
            theta[k] += dt / tauA * (-theta[k] + alpha * fx.adaptationScale() * m[k]);
        }
        System.arraycopy(next, 0, m, 0, n);
        // ignition with hysteresis: content persists until it falls below SUSTAIN (sustained reverberation)
        if (conscious >= 0 && m[conscious] > SUSTAIN) return conscious;
        int best = -1;
        double bv = IGNITION;
        for (int k = 0; k < n; k++) if (m[k] > bv) { bv = m[k]; best = k; }
        conscious = best;
        return best;
    }

    public static final double SUSTAIN = 0.45;
    private int conscious = -1;

    /**
     * "Letting go" of a thought: a top-down release that adds adaptation to one assembly, so it loses the
     * competition sooner (models the disengagement step after meta-awareness notices mind-wandering).
     */
    public void release(int k, double amount) {
        if (k >= 0 && k < theta.length) theta[k] += amount;
    }

    public double[] activity() { return m; }
    public double[] adaptation() { return theta; }
}
