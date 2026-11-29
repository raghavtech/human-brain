package com.neurosim.neuromod;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Neuromodulator concentrations (dimensionless, 1.0 = healthy baseline).
 *
 * <pre>
 * dopamine        VTA/SNc         reward prediction error, motivation, PFC gating
 * serotonin       dorsal raphe    patience, flexibility, mood/valence bias
 * norepinephrine  locus coeruleus arousal, neural gain, exploration (adaptive gain theory)
 * acetylcholine   basal forebrain attention, sensory precision, encoding mode
 * cortisol        HPA axis        stress; inverted-U effects on hippocampus & PFC
 * adenosine       metabolic       sleep pressure (Borbély Process S), 0..1
 * gabaTone        global          inhibitory tone (alcohol, benzodiazepines ↑)
 * glutamateTone   global          excitatory tone (NMDA antagonists ↓)
 * ht2aAgonism     5-HT2A          psychedelic action: weakens priors, raises entropy
 * phasicDopamine  VTA bursts      transient RPE signal (-1..1)
 * </pre>
 */
public class Neuromodulators {
    public double dopamine = 1.0;
    public double serotonin = 1.0;
    public double norepinephrine = 1.0;
    public double acetylcholine = 1.0;
    public double cortisol = 1.0;
    public double adenosine = 0.2;
    public double gabaTone = 1.0;
    public double glutamateTone = 1.0;
    public double ht2aAgonism = 0.0;
    public double phasicDopamine = 0.0;

    public static final String[] NAMES = {"dopamine", "serotonin", "norepinephrine", "acetylcholine", "cortisol",
            "adenosine", "gabaTone", "glutamateTone", "ht2aAgonism"};

    public Neuromodulators copy() {
        Neuromodulators n = new Neuromodulators();
        n.set(toMap());
        n.phasicDopamine = phasicDopamine;
        return n;
    }

    public double get(String name) {
        return switch (name) {
            case "dopamine" -> dopamine;
            case "serotonin" -> serotonin;
            case "norepinephrine" -> norepinephrine;
            case "acetylcholine" -> acetylcholine;
            case "cortisol" -> cortisol;
            case "adenosine" -> adenosine;
            case "gabaTone" -> gabaTone;
            case "glutamateTone" -> glutamateTone;
            case "ht2aAgonism" -> ht2aAgonism;
            case "phasicDopamine" -> phasicDopamine;
            default -> throw new IllegalArgumentException("unknown neuromodulator: " + name);
        };
    }

    public void set(String name, double v) {
        switch (name) {
            case "dopamine" -> dopamine = v;
            case "serotonin" -> serotonin = v;
            case "norepinephrine" -> norepinephrine = v;
            case "acetylcholine" -> acetylcholine = v;
            case "cortisol" -> cortisol = v;
            case "adenosine" -> adenosine = v;
            case "gabaTone" -> gabaTone = v;
            case "glutamateTone" -> glutamateTone = v;
            case "ht2aAgonism" -> ht2aAgonism = v;
            case "phasicDopamine" -> phasicDopamine = v;
            default -> throw new IllegalArgumentException("unknown neuromodulator: " + name);
        }
    }

    public void set(Map<String, Double> values) {
        if (values != null) values.forEach(this::set);
    }

    public Map<String, Double> toMap() {
        Map<String, Double> m = new LinkedHashMap<>();
        for (String n : NAMES) m.put(n, get(n));
        return m;
    }
}
