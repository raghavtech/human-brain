package com.neurosim.mass;

import java.util.List;

/**
 * Macro-scale wiring diagram: 15 functional regions and their long-range projections.
 * Weights are qualitative (0–1), distilled from tract-tracing / DTI literature; signs encode
 * whether the source's output is excitatory (glutamatergic) or inhibitory (GABAergic).
 * Neuromodulatory nuclei (VTA, LC, raphe, basal forebrain) are modelled separately in
 * {@link com.neurosim.neuromod.NeuromodulatorSystem} because they act diffusely.
 */
public final class Connectome {
    private Connectome() {}

    public record Region(String id, String name, String function, boolean inhibitoryOutput, double x, double y) {}

    public static final List<Region> REGIONS = List.of(
            new Region("THAL", "Thalamus", "Sensory relay and gating; thalamocortical rhythms", false, 0.50, 0.55),
            new Region("SENS", "Sensory cortex (V1/A1/S1)", "Feature extraction from the senses", false, 0.85, 0.40),
            new Region("ASSOC", "Association cortex (parietal/temporal)", "Multimodal integration, semantic concepts", false, 0.72, 0.25),
            new Region("PFC", "Dorsolateral prefrontal cortex", "Working memory, planning, top-down control", false, 0.15, 0.25),
            new Region("OFC", "Orbitofrontal / ventromedial PFC", "Value, emotion regulation, fear extinction", false, 0.12, 0.50),
            new Region("ACC", "Anterior cingulate cortex", "Conflict and error monitoring, effort", false, 0.30, 0.20),
            new Region("INS", "Insula", "Interoception, bodily feelings, salience", false, 0.40, 0.45),
            new Region("DMN", "Posterior cingulate / precuneus (DMN hub)", "Self-referential thought, mind-wandering", false, 0.60, 0.12),
            new Region("MOT", "Motor cortex", "Action execution", false, 0.45, 0.08),
            new Region("HPC", "Hippocampus", "Episodic memory, pattern separation/completion, replay", false, 0.62, 0.62),
            new Region("AMY", "Amygdala", "Threat detection, emotional salience, fear learning", false, 0.42, 0.68),
            new Region("STR", "Striatum", "Action selection, reward learning (D1 Go / D2 NoGo)", false, 0.30, 0.48),
            new Region("GP", "Globus pallidus interna / SNr", "Basal ganglia output: tonic inhibition of thalamus", true, 0.35, 0.60),
            new Region("HYP", "Hypothalamus", "Homeostasis, HPA stress axis, arousal", false, 0.38, 0.80),
            new Region("CB", "Cerebellum", "Forward models, timing, error correction", false, 0.80, 0.82));

    public static int index(String id) {
        for (int i = 0; i < REGIONS.size(); i++) if (REGIONS.get(i).id().equals(id)) return i;
        throw new IllegalArgumentException("unknown region " + id);
    }

    /** source → target, weight. Inhibitory sources get negative sign automatically. */
    private static final Object[][] EDGES = {
            {"THAL", "SENS", 0.9}, {"SENS", "THAL", 0.5}, {"THAL", "PFC", 0.5}, {"PFC", "THAL", 0.4},
            {"THAL", "ASSOC", 0.4}, {"THAL", "MOT", 0.5}, {"THAL", "STR", 0.3},
            {"SENS", "ASSOC", 0.8}, {"ASSOC", "SENS", 0.4}, {"ASSOC", "PFC", 0.6}, {"PFC", "ASSOC", 0.5},
            {"ASSOC", "HPC", 0.6}, {"HPC", "ASSOC", 0.5}, {"ASSOC", "DMN", 0.5}, {"DMN", "ASSOC", 0.4},
            {"PFC", "ACC", 0.6}, {"ACC", "PFC", 0.6}, {"PFC", "OFC", 0.5}, {"OFC", "PFC", 0.4},
            {"PFC", "STR", 0.6}, {"PFC", "MOT", 0.5}, {"PFC", "HPC", 0.3}, {"HPC", "PFC", 0.5},
            {"OFC", "AMY", 0.6}, {"AMY", "OFC", 0.5}, {"OFC", "STR", 0.5}, {"OFC", "HYP", 0.3},
            {"ACC", "INS", 0.5}, {"INS", "ACC", 0.5}, {"INS", "AMY", 0.5}, {"AMY", "INS", 0.4},
            {"DMN", "HPC", 0.5}, {"HPC", "DMN", 0.5}, {"DMN", "PFC", 0.3},
            {"HPC", "AMY", 0.4}, {"AMY", "HPC", 0.5}, {"HPC", "HYP", 0.3},
            {"AMY", "HYP", 0.7}, {"AMY", "STR", 0.4}, {"AMY", "ACC", 0.4}, {"SENS", "AMY", 0.3}, {"THAL", "AMY", 0.4},
            {"STR", "GP", 0.9}, {"GP", "THAL", 0.8}, {"HYP", "AMY", 0.2}, {"HYP", "INS", 0.3},
            {"MOT", "CB", 0.6}, {"CB", "THAL", 0.6}, {"SENS", "CB", 0.3}, {"MOT", "STR", 0.4},
    };

    /** C[target][source], row-normalised so total afferent weight ≤ 1. */
    public static double[][] matrix() {
        int n = REGIONS.size();
        double[][] c = new double[n][n];
        for (Object[] e : EDGES) {
            int s = index((String) e[0]), t = index((String) e[1]);
            double w = (Double) e[2];
            c[t][s] = REGIONS.get(s).inhibitoryOutput() ? -w : w;
        }
        for (int t = 0; t < n; t++) {
            double sum = 0;
            for (int s = 0; s < n; s++) sum += Math.abs(c[t][s]);
            if (sum > 1) for (int s = 0; s < n; s++) c[t][s] /= sum;
        }
        return c;
    }

    /** Conduction delay (ms) from schematic distance: ~5 ms + 25 ms per unit distance. */
    public static double[][] delaysMs() {
        int n = REGIONS.size();
        double[][] d = new double[n][n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                Region a = REGIONS.get(i), b = REGIONS.get(j);
                d[i][j] = 5 + 25 * Math.hypot(a.x() - b.x(), a.y() - b.y());
            }
        return d;
    }
}
