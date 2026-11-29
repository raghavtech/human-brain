package com.neurosim.experiment;

import com.neurosim.brain.Brain;
import com.neurosim.brain.Scenario;
import com.neurosim.brain.ScenarioLibrary;
import com.neurosim.circuit.CorticalColumn;
import com.neurosim.cognition.Amygdala;
import com.neurosim.cognition.BasalGanglia;
import com.neurosim.cognition.DriftDiffusion;
import com.neurosim.cognition.PredictiveCoder;
import com.neurosim.math.Linalg;
import com.neurosim.neuromod.Effects;
import com.neurosim.neuromod.Neuromodulators;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Classic laboratory paradigms, runnable against any neuromodulator profile. */
public final class Experiments {
    private Experiments() {}

    private static Neuromodulators profile(Map<String, Double> nm) {
        Neuromodulators n = new Neuromodulators();
        n.set(nm);
        return n;
    }

    /**
     * Pavlovian fear conditioning → extinction → 7-day delay → recall test.
     * Compares a healthy profile with the given profile (default: chronic stress).
     */
    public static Map<String, Object> fearConditioning(Map<String, Map<String, Double>> profiles, int acq, int ext, double delayDays) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> curves = new LinkedHashMap<>();
        for (var p : profiles.entrySet()) {
            Neuromodulators nm = profile(p.getValue());
            Effects fx = Effects.of(nm);
            Amygdala amy = new Amygdala();
            List<Double> acqC = new ArrayList<>(), extC = new ArrayList<>();
            for (int i = 0; i < acq; i++) acqC.add(amy.trial("tone", 1.0, fx, nm));
            for (int i = 0; i < ext; i++) extC.add(amy.trial("tone", 0.0, fx, nm));
            double endExt = amy.response("tone", fx);
            amy.elapseDays(delayDays);
            double recovery = amy.response("tone", fx);
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("acquisition", acqC);
            c.put("extinction", extC);
            c.put("endOfExtinction", endExt);
            c.put("spontaneousRecovery", recovery);
            c.put("pfcEfficacy", fx.pfcEfficacy());
            curves.put(p.getKey(), c);
        }
        out.put("conditions", curves);
        out.put("protocol", Map.of("acquisitionTrials", acq, "extinctionTrials", ext, "delayDays", delayDays));
        out.put("interpretation", "Extinction is new vmPFC learning that inhibits, but does not erase, the amygdala trace. "
                + "Weaker PFC (stress) ⇒ slower extinction and stronger spontaneous recovery — a model of PTSD persistence.");
        return out;
    }

    /**
     * Reinforcement learning under different tonic dopamine levels (OpAL basal ganglia).
     * (a) 4-armed bandit learning curve; (b) risky (1 w.p. 0.5) vs safe (0.5 certain) preference.
     */
    public static Map<String, Object> dopamineBandit(double[] dopamineLevels, int trials, int runs, long seed) {
        double[] probs = {0.8, 0.6, 0.4, 0.2};
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> conds = new LinkedHashMap<>();
        for (double da : dopamineLevels) {
            Neuromodulators nm = new Neuromodulators();
            nm.dopamine = da;
            double temp = Effects.of(nm).explorationTemperature();
            double[] curve = new double[trials];
            double riskyCount = 0;
            Random rng = new Random(seed);
            for (int r = 0; r < runs; r++) {
                BasalGanglia bg = new BasalGanglia(4, seed + r);
                for (int t = 0; t < trials; t++) {
                    int a = bg.choose(da, temp);
                    double rew = rng.nextDouble() < probs[a] ? 1 : 0;
                    bg.learn(a, rew, 1.0, da);
                    if (a == 0) curve[t] += 1.0 / runs;
                }
                BasalGanglia risk = new BasalGanglia(2, seed + 1000 + r);  // 0 = safe, 1 = risky
                for (int t = 0; t < trials; t++) {
                    int a = risk.choose(da, temp);
                    double rew = a == 0 ? 0.5 : (rng.nextDouble() < 0.5 ? 1 : 0);
                    risk.learn(a, rew, 1.0, da);
                    if (t >= trials / 2 && a == 1) riskyCount++;
                }
            }
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("bestArmChoiceCurve", smooth(curve, 5));
            c.put("finalAccuracy", mean(curve, trials - Math.max(1, trials / 5), trials));
            c.put("riskyChoiceRate", riskyCount / (runs * (trials - trials / 2)));
            c.put("temperature", temp);
            conds.put(String.format("DA=%.2f", da), c);
        }
        out.put("conditions", conds);
        out.put("armRewardProbabilities", probs);
        out.put("interpretation", "High tonic DA amplifies D1 'Go' (learned benefits) ⇒ more risk-seeking; low DA amplifies "
                + "D2 'NoGo' (learned costs) ⇒ risk-averse, slower to commit — cf. Parkinson's ON vs OFF medication.");
        return out;
    }

    /** Predictive-coding perception under varying sensory (ACh) and prior (5-HT2A) precision. */
    public static Map<String, Object> perception(double[] sensoryPrecisions, double[] priorPrecisions, long seed) {
        PredictiveCoder pc = new PredictiveCoder(16, 4, seed);
        Random rng = new Random(seed);
        double[] truth = {1.0, -0.5, 0.8, 0.2};
        double[] prior = {-0.5, 0.5, -0.2, 0.6};          // expectation that conflicts with reality
        double[] x = pc.generate(truth, 0.3, rng);
        List<Map<String, Object>> grid = new ArrayList<>();
        for (double ps : sensoryPrecisions)
            for (double pp : priorPrecisions) {
                PredictiveCoder.Result r = pc.infer(x, prior, ps, pp, 300);
                Map<String, Object> g = new LinkedHashMap<>();
                g.put("sensoryPrecision", ps);
                g.put("priorPrecision", pp);
                g.put("priorDominance", r.priorDominance());
                g.put("errorVsTruth", Linalg.norm(Linalg.sub(r.posterior(), truth)));
                g.put("sensoryPredictionError", r.sensoryError());
                g.put("convergenceError", Linalg.norm(Linalg.sub(r.posterior(), r.analyticPosterior())));
                g.put("freeEnergy", downsample(r.freeEnergy(), 60));
                g.put("posterior", r.posterior());
                grid.add(g);
            }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("truth", truth);
        out.put("prior", prior);
        out.put("grid", grid);
        out.put("interpretation", "priorDominance → 1 means the percept follows expectation over evidence (hallucination-like); "
                + "→ 0 means evidence dominates. Psychedelics lower prior precision (REBUS); ACh raises sensory precision.");
        return out;
    }

    public static Map<String, Object> corticalColumn(Map<String, Double> nm, double durationMs, int nExc, int nInh,
                                                     double thalamicDrive, boolean stdp, long seed) {
        CorticalColumn col = new CorticalColumn(nExc, nInh, seed, stdp);
        return col.run(durationMs, profile(nm), thalamicDrive, 15000);
    }

    /** Speed–accuracy trade-off: NE lowers the decision bound, ACh/attention raises drift. Simulated vs analytic. */
    public static Map<String, Object> decision(Map<String, Map<String, Double>> profiles, int trials, long seed) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> conds = new LinkedHashMap<>();
        for (var p : profiles.entrySet()) {
            Neuromodulators nm = profile(p.getValue());
            Effects fx = Effects.of(nm);
            double drift = 0.8 * Math.min(1.5, fx.sensoryPrecision()) * (0.5 + 0.5 * fx.pfcEfficacy());
            double bound = 1.0 / (1 + 0.6 * Math.max(0, nm.norepinephrine - 1)) * (0.7 + 0.3 * nm.serotonin);
            double sigma = 1.0 + 2 * fx.neuralNoise();
            DriftDiffusion ddm = new DriftDiffusion(seed);
            int correct = 0;
            double rt = 0;
            List<Double> rts = new ArrayList<>();
            for (int t = 0; t < trials; t++) {
                DriftDiffusion.Trial tr = ddm.simulate(drift, bound, sigma, 0.3, 0.001);
                if (tr.correct()) correct++;
                rt += tr.rtSec();
                if (rts.size() < 400) rts.add(tr.rtSec());
            }
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("drift", drift);
            c.put("bound", bound);
            c.put("noise", sigma);
            c.put("accuracy", (double) correct / trials);
            c.put("meanRtSec", rt / trials);
            c.put("analyticAccuracy", DriftDiffusion.analyticAccuracy(drift, bound, sigma));
            c.put("analyticMeanRtSec", 0.3 + DriftDiffusion.analyticMeanDecisionTime(drift, bound, sigma));
            c.put("rtSample", rts);
            conds.put(p.getKey(), c);
        }
        out.put("conditions", conds);
        return out;
    }

    /** Run several scenarios with the same seed and tabulate their metrics. */
    public static Map<String, Object> compare(List<String> scenarioIds, double durationSec, long seed) {
        Map<String, Object> table = new LinkedHashMap<>();
        for (String id : scenarioIds) {
            Scenario s = ScenarioLibrary.ALL.get(id);
            if (s == null) throw new IllegalArgumentException("unknown scenario " + id);
            Map<String, Object> r = new Brain(s, null, seed).run(durationSec > 0 ? durationSec : s.defaultDurationSec());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", s.name());
            row.put("metrics", r.get("metrics"));
            row.put("expectations", s.expectations());
            table.put(id, row);
        }
        return Map.of("scenarios", table);
    }

    private static double[] smooth(double[] x, int w) {
        double[] y = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            int a = Math.max(0, i - w), b = Math.min(x.length, i + w + 1);
            double s = 0;
            for (int k = a; k < b; k++) s += x[k];
            y[i] = s / (b - a);
        }
        return y;
    }

    private static double mean(double[] x, int a, int b) {
        double s = 0;
        for (int i = a; i < b; i++) s += x[i];
        return s / (b - a);
    }

    private static double[] downsample(double[] x, int n) { return com.neurosim.math.Signal.downsample(x, n); }
}
