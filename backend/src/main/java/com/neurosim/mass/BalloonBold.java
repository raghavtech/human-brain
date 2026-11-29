package com.neurosim.mass;

/**
 * Balloon–Windkessel haemodynamic model (Friston et al. 2003): converts neural activity z(t)
 * into a simulated fMRI BOLD signal, so emulated experiments can be compared with imaging.
 * <pre>
 *   ds/dt = z − κ s − γ (f − 1)                    vasodilatory signal
 *   df/dt = s                                       blood inflow
 *   τ dv/dt = f − v^{1/α}                           blood volume
 *   τ dq/dt = f·(1 − (1−ρ)^{1/f})/ρ − v^{1/α}·q/v   deoxyhaemoglobin
 *   y = V₀ [k₁(1−q) + k₂(1−q/v) + k₃(1−v)]
 * </pre>
 */
public class BalloonBold {
    private static final double KAPPA = 0.65, GAMMA = 0.41, TAU = 0.98, ALPHA = 0.32, RHO = 0.34, V0 = 0.02;
    private static final double K1 = 7 * RHO, K2 = 2, K3 = 2 * RHO - 0.2;
    private final double[] s, f, v, q;

    public BalloonBold(int n) {
        s = new double[n]; f = new double[n]; v = new double[n]; q = new double[n];
        java.util.Arrays.fill(f, 1); java.util.Arrays.fill(v, 1); java.util.Arrays.fill(q, 1);
    }

    /** dt in seconds; z = neural activity per region (baseline-subtracted). Returns BOLD % signal. */
    public double[] step(double[] z, double dt) {
        int n = z.length;
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            double ds = z[i] - KAPPA * s[i] - GAMMA * (f[i] - 1);
            double df = s[i];
            double vPow = Math.pow(v[i], 1 / ALPHA);
            double dv = (f[i] - vPow) / TAU;
            double dq = (f[i] * (1 - Math.pow(1 - RHO, 1 / f[i])) / RHO - vPow * q[i] / v[i]) / TAU;
            s[i] += dt * ds;
            f[i] = Math.max(0.1, f[i] + dt * df);
            v[i] = Math.max(0.1, v[i] + dt * dv);
            q[i] = Math.max(0.1, q[i] + dt * dq);
            y[i] = 100 * V0 * (K1 * (1 - q[i]) + K2 * (1 - q[i] / v[i]) + K3 * (1 - v[i]));
        }
        return y;
    }
}
