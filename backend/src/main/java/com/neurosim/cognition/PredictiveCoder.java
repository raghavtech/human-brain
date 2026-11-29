package com.neurosim.cognition;

import com.neurosim.math.Linalg;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Perception as Bayesian inference — linear-Gaussian predictive coding (Rao & Ballard; Friston).
 * Generative model:  x = W μ + ε_x,   μ ~ N(μ_prior, Π_p⁻¹),   ε_x ~ N(0, Π_s⁻¹).
 * Neural dynamics perform gradient descent on variational free energy:
 * <pre>
 *   F      = ½ Π_s ‖x − Wμ‖² + ½ Π_p ‖μ − μ_prior‖² − ½ (n_x ln Π_s + n_μ ln Π_p)
 *   dμ/dt  = Π_s Wᵀ (x − Wμ) − Π_p (μ − μ_prior)          (prediction errors drive belief updates)
 *   fixed point μ* = (Π_s WᵀW + Π_p I)⁻¹ (Π_s Wᵀ x + Π_p μ_prior)
 * </pre>
 * Precision = neuromodulation: ACh ↑ sensory precision; 5-HT2A agonism ↓ prior precision
 * (REBUS model of psychedelics); overly precise priors ⇒ hallucination-like percepts.
 */
public class PredictiveCoder {
    public final int nObs, nLatent;
    public final double[][] w;

    public record Result(double[] posterior, double[] freeEnergy, double priorDominance, double sensoryError,
                         double[] analyticPosterior) {}

    public PredictiveCoder(int nObs, int nLatent, long seed) {
        this.nObs = nObs; this.nLatent = nLatent;
        Random rng = new Random(seed);
        w = new double[nObs][nLatent];
        for (double[] row : w) for (int j = 0; j < nLatent; j++) row[j] = rng.nextGaussian() / Math.sqrt(nLatent);
    }

    public double[] generate(double[] mu, double noiseSd, Random rng) {
        double[] x = Linalg.matVec(w, mu);
        for (int i = 0; i < x.length; i++) x[i] += noiseSd * rng.nextGaussian();
        return x;
    }

    public Result infer(double[] x, double[] prior, double piS, double piP, int steps) {
        double[] mu = prior.clone();
        List<Double> fe = new ArrayList<>();
        double lr = 0.5 / (piS * maxEigApprox() + piP);   // stable step size
        for (int t = 0; t < steps; t++) {
            double[] eps = Linalg.sub(x, Linalg.matVec(w, mu));
            double[] grad = Linalg.matTVec(w, eps);
            for (int j = 0; j < nLatent; j++) mu[j] += lr * (piS * grad[j] - piP * (mu[j] - prior[j]));
            fe.add(freeEnergy(x, mu, prior, piS, piP));
        }
        // analytic fixed point (validation) and data-only estimate (Π_p → 0)
        double[] analytic = fixedPoint(x, prior, piS, piP);
        double[] dataOnly = fixedPoint(x, prior, 1, 1e-6);
        double dPrior = Linalg.norm(Linalg.sub(mu, dataOnly)), dSpan = Linalg.norm(Linalg.sub(prior, dataOnly));
        double sens = Linalg.norm(Linalg.sub(x, Linalg.matVec(w, mu))) / Math.sqrt(nObs);
        return new Result(mu, fe.stream().mapToDouble(Double::doubleValue).toArray(),
                dSpan == 0 ? 0 : dPrior / dSpan, sens, analytic);
    }

    public double[] fixedPoint(double[] x, double[] prior, double piS, double piP) {
        double[][] a = new double[nLatent][nLatent];
        for (int i = 0; i < nLatent; i++)
            for (int j = 0; j < nLatent; j++) {
                double s = 0;
                for (int k = 0; k < nObs; k++) s += w[k][i] * w[k][j];
                a[i][j] = piS * s + (i == j ? piP : 0);
            }
        double[] wtx = Linalg.matTVec(w, x);
        double[] b = new double[nLatent];
        for (int i = 0; i < nLatent; i++) b[i] = piS * wtx[i] + piP * prior[i];
        return Linalg.solve(a, b);
    }

    public double freeEnergy(double[] x, double[] mu, double[] prior, double piS, double piP) {
        double[] es = Linalg.sub(x, Linalg.matVec(w, mu)), ep = Linalg.sub(mu, prior);
        return 0.5 * piS * Linalg.dot(es, es) + 0.5 * piP * Linalg.dot(ep, ep)
                - 0.5 * (nObs * Math.log(piS) + nLatent * Math.log(piP));
    }

    private double maxEigApprox() {   // Frobenius norm² bounds the largest eigenvalue of WᵀW
        double s = 0;
        for (double[] row : w) for (double v : row) s += v * v;
        return s;
    }
}
