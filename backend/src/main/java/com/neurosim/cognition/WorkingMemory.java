package com.neurosim.cognition;

import com.neurosim.math.Linalg;
import com.neurosim.neuromod.Effects;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Prefrontal working memory: a capacity-limited buffer (Cowan's ~4 items) with dopamine-gated
 * updating (PBWM model, O'Reilly & Frank 2006).
 * <pre>
 *   capacity K = 1 + round(3 · pfcEfficacy)
 *   P(gate)    = σ(4 (relevance + 0.5·DA_phasic + 0.3|valence| − 0.3))
 *   strength   decays with τ = 2 + 6 · pfcEfficacy seconds; rehearsal (re-ignition) refreshes it.
 * </pre>
 */
public class WorkingMemory {
    public static class Item {
        public final int concept;
        public double strength;
        Item(int c, double s) { concept = c; strength = s; }
    }

    private final List<Item> items = new ArrayList<>();
    private final Random rng;

    public WorkingMemory(long seed) { rng = new Random(seed); }

    public int capacity(Effects fx) { return 1 + (int) Math.round(3 * Math.min(1.0, fx.pfcEfficacy())); }

    public void offer(int concept, double relevance, double valence, Effects fx, double phasicDa) {
        for (Item it : items) if (it.concept == concept) { it.strength = 1; return; }  // rehearsal
        double p = Linalg.sigmoid(4 * (relevance + 0.5 * phasicDa + 0.3 * Math.abs(valence) - 0.3));
        if (rng.nextDouble() > p) return;
        int cap = capacity(fx);
        while (items.size() >= cap) {
            Item weakest = items.get(0);
            for (Item it : items) if (it.strength < weakest.strength) weakest = it;
            items.remove(weakest);
        }
        items.add(new Item(concept, 1));
    }

    public void decay(double dt, Effects fx) {
        double tau = 2 + 6 * fx.pfcEfficacy();
        for (Item it : items) it.strength *= Math.exp(-dt / tau);
        items.removeIf(it -> it.strength < 0.15);
        int cap = capacity(fx);
        while (items.size() > cap) items.remove(0);
    }

    public List<Item> items() { return items; }
}
