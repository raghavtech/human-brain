package com.neurosim.cognition;

import java.util.Random;

/**
 * Drift-diffusion model of two-choice decisions (Ratcliff): evidence x accumulates
 * <pre>  dx = v dt + σ dW,   decide at x = ±a,   RT = T_er + decision time</pre>
 * Closed forms (start at 0, symmetric bounds) used to validate the simulator:
 * <pre>
 *   P(correct)   = 1 / (1 + e^{−2va/σ²})
 *   E[DT]        = (a/v) · tanh(va/σ²)
 * </pre>
 * Neuromodulation: NE/urgency lowers a (fast, error-prone); attention (ACh) raises v.
 */
public class DriftDiffusion {
    public record Trial(boolean correct, double rtSec) {}

    private final Random rng;
    public DriftDiffusion(long seed) { rng = new Random(seed); }

    public Trial simulate(double drift, double bound, double sigma, double nonDecision, double dt) {
        double x = 0, t = 0;
        double sq = sigma * Math.sqrt(dt);
        while (Math.abs(x) < bound && t < 10) { x += drift * dt + sq * rng.nextGaussian(); t += dt; }
        return new Trial(x >= bound, nonDecision + t);
    }

    public static double analyticAccuracy(double v, double a, double sigma) {
        return 1 / (1 + Math.exp(-2 * v * a / (sigma * sigma)));
    }

    public static double analyticMeanDecisionTime(double v, double a, double sigma) {
        if (Math.abs(v) < 1e-9) return a * a / (sigma * sigma);
        return (a / v) * Math.tanh(v * a / (sigma * sigma));
    }
}
