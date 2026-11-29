package com.neurosim.neuron;

import java.util.Arrays;

/**
 * Leaky integrate-and-fire neurons: τ_m dv/dt = −(v − v_rest) + R·I, with absolute refractoriness.
 * Has a closed-form f–I curve, used to validate the integrator.
 */
public class LifPopulation {
    public final int n;
    public final double tauM, vRest, vTh, vReset, tRef, rM;
    public final double[] v, ref;

    public LifPopulation(int n) { this(n, 20, -70, -50, -65, 2, 1); }

    public LifPopulation(int n, double tauM, double vRest, double vTh, double vReset, double tRef, double rM) {
        this.n = n; this.tauM = tauM; this.vRest = vRest; this.vTh = vTh;
        this.vReset = vReset; this.tRef = tRef; this.rM = rM;
        v = new double[n]; ref = new double[n];
        Arrays.fill(v, vRest);
    }

    public boolean[] step(double[] input, double dt) {
        boolean[] fired = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (ref[i] > 0) { ref[i] -= dt; continue; }
            v[i] += dt * (-(v[i] - vRest) + rM * input[i]) / tauM;
            if (v[i] >= vTh) { fired[i] = true; v[i] = vReset; ref[i] = tRef; }
        }
        return fired;
    }

    /** f(I) = 1 / (t_ref + τ ln((RI − (v_reset − v_rest)) / (RI − (v_th − v_rest)))) in Hz. */
    public double analyticRate(double current) {
        double drive = rM * current, gapTh = vTh - vRest, gapReset = vReset - vRest;
        if (drive <= gapTh) return 0;
        return 1000.0 / (tRef + tauM * Math.log((drive - gapReset) / (drive - gapTh)));
    }
}
