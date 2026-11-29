package com.neurosim.neuron;

import java.util.Random;

/**
 * Izhikevich (2003) spiking neurons, vectorised over a population.
 * <pre>
 *   dv/dt = 0.04v² + 5v + 140 − u + I
 *   du/dt = a(bv − u)
 *   if v ≥ 30 mV:  v ← c,  u ← u + d
 * </pre>
 * Two variables reproduce >20 cortical firing patterns at ~13 FLOPs per step.
 */
public class IzhikevichPopulation {
    public enum Type {
        RS(0.02, 0.20, -65, 8),    // regular-spiking pyramidal
        IB(0.02, 0.20, -55, 4),    // intrinsically bursting (L5)
        CH(0.02, 0.20, -50, 2),    // chattering (gamma)
        FS(0.10, 0.20, -65, 2),    // fast-spiking PV+ basket cell
        LTS(0.02, 0.25, -65, 2),   // low-threshold SOM+ interneuron
        TC(0.02, 0.25, -65, 0.05), // thalamocortical relay
        RZ(0.10, 0.26, -65, 2);    // resonator

        final double a, b, c, d;
        Type(double a, double b, double c, double d) { this.a = a; this.b = b; this.c = c; this.d = d; }
        boolean excitatory() { return this == RS || this == IB || this == CH; }
    }

    public final int n;
    public final Type type;
    public final double[] a, b, c, d, v, u;

    public IzhikevichPopulation(int n, Type type, double heterogeneity, Random rng) {
        this.n = n;
        this.type = type;
        a = new double[n]; b = new double[n]; c = new double[n]; d = new double[n];
        v = new double[n]; u = new double[n];
        for (int i = 0; i < n; i++) {
            double r = rng.nextDouble() * heterogeneity;
            if (type.excitatory()) {        // RS ↔ CH continuum (Izhikevich 2003)
                a[i] = type.a; b[i] = type.b;
                c[i] = type.c + 15 * r * r;
                d[i] = type.d - 6 * r * r;
            } else {
                a[i] = type.a + 0.08 * r; b[i] = type.b - 0.05 * r;
                c[i] = type.c; d[i] = type.d;
            }
            v[i] = -65;
            u[i] = b[i] * v[i];
        }
    }

    /** Advance by dt ms; returns spike flags. */
    public boolean[] step(double[] input, double dt) {
        boolean[] fired = new boolean[n];
        for (int i = 0; i < n; i++) {
            double vi = v[i], ui = u[i];
            for (int h = 0; h < 2; h++) {          // two half steps for stability
                vi += 0.5 * dt * (0.04 * vi * vi + 5 * vi + 140 - ui + input[i]);
                if (vi > 30) vi = 30;
            }
            ui += dt * a[i] * (b[i] * vi - ui);
            if (vi >= 30) { fired[i] = true; vi = c[i]; ui += d[i]; }
            v[i] = vi; u[i] = ui;
        }
        return fired;
    }
}
