package com.neurosim.neuromod;

import static com.neurosim.math.Linalg.clip;

/**
 * Functional consequences of a neuromodulator state. Every circuit reads its operating
 * regime from here, so a change in chemistry propagates to neurons, memory and thought.
 * All values dimensionless, ~1 = normal.
 */
public record Effects(
        double corticalGain,          // slope of neural input-output curves (NE, ACh ↑; sleep pressure ↓)
        double pfcEfficacy,           // working memory / top-down control — inverted-U in DA, NE, cortisol (Arnsten)
        double hippocampalEfficacy,   // episodic encoding & recall — inverted-U in cortisol (Diamond 2007)
        double plasticity,            // learning-rate multiplier (phasic DA × ACh)
        double explorationTemperature,// softmax temperature (tonic NE ↑, low DA ↑)
        double negativityBias,        // weighting of negative content (low 5-HT, high cortisol)
        double sensoryPrecision,      // confidence in bottom-up evidence (ACh, NE)
        double priorPrecision,        // confidence in top-down expectation (5-HT2A ↓)
        double neuralNoise,           // stochasticity of firing (adenosine, 5-HT2A, extreme NE, low DA)
        double adaptationScale,       // neural fatigue that ends a thought; low 5-HT ↓ ⇒ perseveration
        double inhibition,            // global GABA tone
        double excitation,            // global glutamate tone
        double associationFlattening, // loss of specificity in associative links (5-HT2A)
        double motivation             // tonic DA
) {
    public static double invertedU(double x, double optimum, double width) {
        return Math.exp(-((x - optimum) * (x - optimum)) / (2 * width * width));
    }

    public static Effects of(Neuromodulators s) {
        double sleepy = Math.max(s.adenosine - 0.5, 0);
        double gabaExcess = Math.max(s.gabaTone - 1, 0);   // alcohol / benzodiazepines
        double glu = Math.min(s.glutamateTone, 1.2);
        double gain = 1 + 0.35 * (s.norepinephrine - 1) + 0.2 * (s.acetylcholine - 1) - 0.8 * sleepy;
        double pfc = invertedU(s.dopamine, 1.05, 0.55) * invertedU(s.norepinephrine, 1.1, 0.7)
                * invertedU(s.cortisol, 1.0, 1.1) * (1 - 0.9 * sleepy) * (1 - 0.6 * gabaExcess) * glu;
        double hpc = invertedU(s.cortisol, 1.1, 0.9) * (1 - 0.7 * sleepy) * (1 - 0.9 * gabaExcess) * glu
                * (0.7 + 0.3 * Math.min(s.acetylcholine, 1.5) / 1.5);
        return new Effects(
                clip(gain, 0.3, 2.5),
                clip(pfc, 0.05, 1.2),
                clip(hpc, 0.05, 1.2),
                clip((1 + s.phasicDopamine) * s.acetylcholine, 0, 3),
                0.15 * (1 + 1.5 * Math.max(s.norepinephrine - 1.3, 0)) * (1 + 0.6 * Math.max(1 - s.dopamine, 0)),
                clip(0.8 * (1 - s.serotonin) + 0.25 * (s.cortisol - 1), -0.5, 1.0),
                clip(s.acetylcholine * (0.7 + 0.3 * s.norepinephrine), 0.05, 4),
                clip(1 / (1 + 3 * s.ht2aAgonism), 0.05, 2),
                0.04 * (1 + 3 * sleepy + 1.5 * s.ht2aAgonism + 0.6 * Math.max(s.norepinephrine - 1.4, 0)
                        + 0.8 * Math.max(1 - s.dopamine, 0)),
                clip(0.55 + 0.45 * s.serotonin, 0.2, 1.6),
                s.gabaTone,
                s.glutamateTone,
                clip(0.6 * s.ht2aAgonism, 0, 0.9),
                s.dopamine);
    }
}
