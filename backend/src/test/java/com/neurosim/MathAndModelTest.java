package com.neurosim;

import com.neurosim.cognition.ConceptWorld;
import com.neurosim.cognition.DriftDiffusion;
import com.neurosim.cognition.Hippocampus;
import com.neurosim.cognition.PredictiveCoder;
import com.neurosim.math.Info;
import com.neurosim.math.Linalg;
import com.neurosim.math.Signal;
import com.neurosim.neuromod.Effects;
import com.neurosim.neuromod.Neuromodulators;
import com.neurosim.neuron.IzhikevichPopulation;
import com.neurosim.neuron.LifPopulation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Numerical components validated against closed-form results. */
class MathAndModelTest {

    @Test
    void fftRecoversSinusoidFrequency() {
        double fs = 1000, f = 10;
        double[] x = new double[4096];
        for (int i = 0; i < x.length; i++) x[i] = Math.sin(2 * Math.PI * f * i / fs);
        assertEquals(f, Signal.peakFrequency(x, fs, 1), 0.6);
        double[] bands = Signal.relativeBandPowers(x, fs);
        assertTrue(bands[2] > 0.9, "10 Hz power should fall in the alpha band");
    }

    @Test
    void fftInverseRoundTrip() {
        double[] re = {1, 2, 3, 4, 5, 6, 7, 8}, im = new double[8];
        double[] orig = re.clone();
        Signal.fft(re, im);
        Signal.ifft(re, im);
        for (int i = 0; i < 8; i++) assertEquals(orig[i], re[i], 1e-9);
    }

    @Test
    void lifMatchesAnalyticRate() {
        LifPopulation lif = new LifPopulation(1);
        double current = 30;
        int spikes = 0;
        double dt = 0.01;
        for (int t = 0; t < (int) (2000 / dt); t++) if (lif.step(new double[]{current}, dt)[0]) spikes++;
        assertEquals(lif.analyticRate(current), spikes / 2.0, 2.0);
    }

    @Test
    void izhikevichRegularSpikingFiresUnderDrive() {
        IzhikevichPopulation p = new IzhikevichPopulation(1, IzhikevichPopulation.Type.RS, 0, new Random(1));
        int spikes = 0;
        for (int t = 0; t < 1000; t++) if (p.step(new double[]{10}, 1.0)[0]) spikes++;
        assertTrue(spikes > 5 && spikes < 60, "RS neuron at I=10 should fire tonically, got " + spikes);
    }

    @Test
    void driftDiffusionMatchesClosedForm() {
        DriftDiffusion ddm = new DriftDiffusion(11);
        double v = 1.0, a = 1.0, s = 1.0;
        int n = 4000, correct = 0;
        double rt = 0;
        for (int i = 0; i < n; i++) {
            DriftDiffusion.Trial t = ddm.simulate(v, a, s, 0, 0.001);
            if (t.correct()) correct++;
            rt += t.rtSec();
        }
        assertEquals(DriftDiffusion.analyticAccuracy(v, a, s), (double) correct / n, 0.03);
        assertEquals(DriftDiffusion.analyticMeanDecisionTime(v, a, s), rt / n, 0.05);
    }

    @Test
    void predictiveCodingConvergesToBayesPosterior() {
        PredictiveCoder pc = new PredictiveCoder(16, 4, 3);
        double[] x = pc.generate(new double[]{1, -0.5, 0.8, 0.2}, 0.3, new Random(3));
        PredictiveCoder.Result r = pc.infer(x, new double[]{-0.5, 0.5, -0.2, 0.6}, 1, 1, 2000);
        assertTrue(Linalg.norm(Linalg.sub(r.posterior(), r.analyticPosterior())) < 1e-3);
        double[] fe = r.freeEnergy();
        assertTrue(fe[fe.length - 1] <= fe[0], "free energy must decrease during inference");
        // stronger priors pull the percept toward expectation
        double weak = pc.infer(x, new double[]{-0.5, 0.5, -0.2, 0.6}, 1, 0.1, 2000).priorDominance();
        double strong = pc.infer(x, new double[]{-0.5, 0.5, -0.2, 0.6}, 1, 10, 2000).priorDominance();
        assertTrue(strong > weak);
    }

    @Test
    void hippocampusCompletesEpisodesFromPartialCues() {
        ConceptWorld w = new ConceptWorld(1);
        Hippocampus h = new Hippocampus(w.patternDim, 2);
        int[][] pairs = {{0, 5}, {8, 13}, {20, 25}, {2, 30}};
        for (int[] p : pairs) {
            boolean[] ep = new boolean[w.patternDim];
            for (int i = 0; i < ep.length; i++) ep[i] = w.patterns[p[0]][i] || w.patterns[p[1]][i];
            assertTrue(h.encode(ep, 1.0));
        }
        for (int[] p : pairs) {
            boolean[] rec = h.recall(w.patterns[p[0]], 1.0, 40);
            assertTrue(Hippocampus.overlap(w.patterns[p[1]], rec) > 0.6, "partner of " + p[0] + " not completed");
        }
    }

    @Test
    void dentateGyrusSeparatesSimilarPatterns() {
        Hippocampus h = new Hippocampus(200, 4);
        Random rng = new Random(4);
        boolean[] a = new boolean[200], b;
        for (int i = 0; i < 20; i++) a[rng.nextInt(200)] = true;
        b = a.clone();
        int flipped = 0;   // move ~25% of active bits
        for (int i = 0; i < 200 && flipped < 5; i++) if (b[i]) { b[i] = false; b[(i + 97) % 200] = true; flipped++; }
        double inputOverlap = Hippocampus.overlap(a, b);
        double dgOverlap = Hippocampus.overlap(h.separate(a), h.separate(b));
        assertTrue(dgOverlap < inputOverlap, "DG should decorrelate: in=" + inputOverlap + " dg=" + dgOverlap);
    }

    @Test
    void effectsShowInvertedUForPrefrontalCortex() {
        double low = pfcAtDopamine(0.3), mid = pfcAtDopamine(1.05), high = pfcAtDopamine(2.5);
        assertTrue(mid > low && mid > high, "PFC efficacy should be an inverted-U in dopamine");
    }

    private static double pfcAtDopamine(double da) {
        Neuromodulators n = new Neuromodulators();
        n.dopamine = da;
        return Effects.of(n).pfcEfficacy();
    }

    @Test
    void informationMeasures() {
        assertEquals(0, Info.transitionEntropy(List.of("a", "b", "a", "b", "a", "b")), 1e-9);
        assertTrue(Info.transitionEntropy(List.of("a", "b", "a", "c", "a", "b", "a", "c")) > 0.5);
        boolean[] periodic = new boolean[1000], random = new boolean[1000];
        Random rng = new Random(1);
        for (int i = 0; i < 1000; i++) { periodic[i] = i % 2 == 0; random[i] = rng.nextBoolean(); }
        assertTrue(Info.lempelZiv(random) > 3 * Info.lempelZiv(periodic));
    }
}
