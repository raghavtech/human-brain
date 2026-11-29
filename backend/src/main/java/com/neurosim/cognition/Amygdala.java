package com.neurosim.cognition;

import com.neurosim.neuromod.Effects;
import com.neurosim.neuromod.Neuromodulators;

import java.util.HashMap;
import java.util.Map;

/**
 * Amygdala fear learning with a separate vmPFC extinction memory (Milad & Quirk).
 * <pre>
 *   fear response   R = max(0, V − pfc · E)
 *   prediction err  δ = US − R
 *   δ > 0 :  V += α_V · (1 + 0.5(NE−1)) · δ          (arousal boosts acquisition, lateral amygdala)
 *   δ < 0 :  E += α_E · pfc · (−δ)                   (extinction is new inhibitory learning in vmPFC)
 *   E decays slowly ⇒ spontaneous recovery; low pfc (stress) ⇒ impaired extinction recall.
 * </pre>
 * V is never erased by extinction, matching renewal / reinstatement phenomena.
 */
public class Amygdala {
    private final Map<String, Double> v = new HashMap<>(), e = new HashMap<>();
    public double alphaV = 0.3, alphaE = 0.15, extinctionDecayPerDay = 0.4;

    public double response(String cs, Effects fx) {
        return Math.max(0, v.getOrDefault(cs, 0.0) - fx.pfcEfficacy() * e.getOrDefault(cs, 0.0));
    }

    /** One conditioning/extinction trial. Returns the fear response *before* learning. */
    public double trial(String cs, double us, Effects fx, Neuromodulators nm) {
        double r = response(cs, fx);
        double delta = us - r;
        if (delta > 0) v.merge(cs, alphaV * (1 + 0.5 * (nm.norepinephrine - 1)) * delta, Double::sum);
        else e.merge(cs, alphaE * fx.pfcEfficacy() * (-delta), Double::sum);
        return r;
    }

    /** Passage of time: extinction memory is more labile than fear memory. */
    public void elapseDays(double days) {
        e.replaceAll((k, val) -> val * Math.exp(-extinctionDecayPerDay * days));
    }

    /** Threat appraisal of a conscious concept: innate valence + learned fear. */
    public double appraise(ConceptWorld.Concept c, Effects fx) {
        double innate = Math.max(0, -c.valence()) * (1 + Math.max(0, fx.negativityBias()));
        return Math.min(1.5, 0.6 * innate + response(c.name(), fx));
    }

    public Map<String, Double> fearValues() { return v; }
    public Map<String, Double> extinctionValues() { return e; }
}
