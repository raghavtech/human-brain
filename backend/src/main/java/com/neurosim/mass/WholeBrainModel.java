package com.neurosim.mass;

import com.neurosim.neuromod.Effects;
import com.neurosim.neuromod.Neuromodulators;

import java.util.Random;

/**
 * Level 2 — whole-brain neural-mass model. Each region is a Wilson–Cowan excitatory/inhibitory pair:
 * <pre>
 *   τ_E dE_i/dt = −E_i + (1 − E_i) S_E( g_i (c₁E_i − c₂I_i + G Σ_j C_ij E_j(t − d_ij) + P_i) + ξ )
 *   τ_I dI_i/dt = −I_i + (1 − I_i) S_I( c₃E_i − c₄ I_i · gaba )
 *   S(x) = 1/(1+e^{−a(x−θ)}) − 1/(1+e^{aθ})
 * </pre>
 * with axonal delays d_ij, region-specific neuromodulatory gain g_i and external drive P_i.
 * Produces oscillations (alpha–gamma), functional connectivity and (via {@link BalloonBold}) BOLD.
 */
public class WholeBrainModel {
    public final int n;
    private final double[][] c;
    private final int[][] delaySteps;
    private final double[] e, i;
    private final double[][] history;   // ring buffer of E
    private int head = 0;
    private final double dtMs;
    private final Random rng;
    // baseDrive 1.25 sits just inside the Wilson–Cowan limit cycle (~10 Hz alpha); extra drive shifts toward beta
    public double globalCoupling = 1.0, baseDrive = 0.85, noiseScale = 3.0;

    private static final double C1 = 16, C2 = 12, C3 = 15, C4 = 3;
    private static final double AE = 1.3, TE = 4, AI = 2, TI = 3.7;
    private static final double TAU_E = 8, TAU_I = 16;  // ms ⇒ intrinsic rhythm in alpha/beta range

    public WholeBrainModel(double dtMs, long seed) {
        this.n = Connectome.REGIONS.size();
        this.c = Connectome.matrix();
        this.dtMs = dtMs;
        double[][] d = Connectome.delaysMs();
        delaySteps = new int[n][n];
        int maxD = 1;
        for (int a = 0; a < n; a++)
            for (int b = 0; b < n; b++) { delaySteps[a][b] = Math.max(1, (int) Math.round(d[a][b] / dtMs)); maxD = Math.max(maxD, delaySteps[a][b]); }
        history = new double[maxD + 1][n];
        e = new double[n]; i = new double[n];
        rng = new Random(seed);
        for (int k = 0; k < n; k++) { e[k] = 0.1 * rng.nextDouble(); i[k] = 0.1 * rng.nextDouble(); }
    }

    private static double sig(double x, double a, double th) {
        return 1 / (1 + Math.exp(-a * (x - th))) - 1 / (1 + Math.exp(a * th));
    }

    /** Region-specific gain: how each area's receptor profile responds to the chemical milieu. */
    public static double[] regionalGain(Effects fx, Neuromodulators nm) {
        int n = Connectome.REGIONS.size();
        double[] g = new double[n];
        for (int k = 0; k < n; k++) {
            String id = Connectome.REGIONS.get(k).id();
            double base = fx.corticalGain() * fx.excitation();
            g[k] = switch (id) {
                case "PFC", "ACC" -> base * (0.6 + 0.4 * fx.pfcEfficacy());
                case "HPC" -> base * (0.6 + 0.4 * fx.hippocampalEfficacy());
                case "AMY" -> base * (1 + 0.25 * (nm.cortisol - 1) + 0.2 * (nm.norepinephrine - 1) - 0.15 * (nm.serotonin - 1));
                case "STR", "OFC" -> base * (0.8 + 0.2 * nm.dopamine);
                case "SENS", "THAL" -> base * (0.8 + 0.2 * fx.sensoryPrecision());
                case "DMN" -> base * (1 + 0.3 * nm.ht2aAgonism);
                default -> base;
            };
        }
        return g;
    }

    /** One Euler step. drive = external input P_i per region. Returns E (shared buffer, copy if storing). */
    public double[] step(double[] drive, double[] gain, double inhibition, double noise) {
        int now = head;
        double sqdt = Math.sqrt(dtMs);
        double[] ne = new double[n], ni = new double[n];
        for (int k = 0; k < n; k++) {
            double net = 0;
            for (int j = 0; j < n; j++) {
                if (c[k][j] == 0) continue;
                int idx = Math.floorMod(now - delaySteps[k][j], history.length);
                net += c[k][j] * history[idx][j];
            }
            // local E/I loop is intrinsic; neuromodulatory gain scales responsiveness to afferent input
            double xe = C1 * e[k] - C2 * i[k] * inhibition
                    + gain[k] * (globalCoupling * net + baseDrive + drive[k])
                    + noiseScale * noise * rng.nextGaussian() / sqdt;
            double xi = C3 * e[k] - C4 * i[k];
            ne[k] = e[k] + dtMs / TAU_E * (-e[k] + (1 - e[k]) * sig(xe, AE, TE));
            ni[k] = i[k] + dtMs / TAU_I * (-i[k] + (1 - i[k]) * sig(xi, AI, TI));
            ne[k] = Math.max(0, Math.min(1, ne[k]));
            ni[k] = Math.max(0, Math.min(1, ni[k]));
        }
        System.arraycopy(ne, 0, e, 0, n);
        System.arraycopy(ni, 0, i, 0, n);
        head = (head + 1) % history.length;
        System.arraycopy(e, 0, history[head], 0, n);
        return e;
    }
}
