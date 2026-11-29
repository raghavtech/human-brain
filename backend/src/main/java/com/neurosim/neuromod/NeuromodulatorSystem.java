package com.neurosim.neuromod;

import java.util.Map;

/**
 * First-order kinetics toward set-points plus event-driven release:
 * <pre>  dx/dt = (x_set − x)/τ_x + release_x(events)</pre>
 * Adenosine follows the two-process model of sleep:
 * <pre>  awake: dS/dt = (1 − S)/τ_w (τ_w≈18.2 h)    asleep: dS/dt = −S/τ_s (τ_s≈4.2 h)</pre>
 */
public class NeuromodulatorSystem {
    private static final Map<String, Double> TAU = Map.of(   // seconds
            "dopamine", 2.0, "serotonin", 20.0, "norepinephrine", 1.0, "acetylcholine", 1.5,
            "cortisol", 60.0, "gabaTone", 30.0, "glutamateTone", 30.0, "ht2aAgonism", 120.0);

    private final Neuromodulators setpoints;
    private final Neuromodulators state;
    private final double threatSensitivity;
    private final double timeCompression;

    public NeuromodulatorSystem(Map<String, Double> setpointOverrides, double threatSensitivity, double timeCompression) {
        this.setpoints = new Neuromodulators();
        this.setpoints.set(setpointOverrides);
        this.state = setpoints.copy();
        this.threatSensitivity = threatSensitivity;
        this.timeCompression = timeCompression;
    }

    public Effects step(double dt, double rpe, double threat, double novelty, boolean awake) {
        for (var e : TAU.entrySet()) {
            double x = state.get(e.getKey());
            state.set(e.getKey(), x + dt * (setpoints.get(e.getKey()) - x) / e.getValue());
        }
        threat *= threatSensitivity;
        state.norepinephrine += dt * (1.5 * threat + 0.8 * novelty);  // LC drive
        state.cortisol += dt * 0.04 * threat;                          // slow HPA axis
        state.acetylcholine += dt * 0.6 * novelty;
        state.serotonin -= dt * 0.005 * threat;
        state.dopamine += dt * 0.4 * Math.max(rpe, 0);
        state.phasicDopamine = Math.max(-1, Math.min(1, rpe));

        double tdt = dt * timeCompression;
        if (awake) state.adenosine += tdt * (1 - state.adenosine) / (18.2 * 3600);
        else state.adenosine -= tdt * state.adenosine / (4.2 * 3600);

        for (String n : Neuromodulators.NAMES) state.set(n, Math.max(0, Math.min(5, state.get(n))));
        return Effects.of(state);
    }

    public Neuromodulators state() { return state; }
    public Effects effects() { return Effects.of(state); }
}
