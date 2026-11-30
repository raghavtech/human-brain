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

    /**
     * Move the set-points mid-run (a new part of the day). Levels then drift toward them with their own time
     * constants, so slow chemicals carry over: cortisol from a stressful shift lingers into the evening.
     * Adenosine (sleep pressure) is set directly, since a day segment stands for hours of elapsed time.
     */
    public void retarget(Map<String, Double> newSetpoints) { retarget(newSetpoints, 0); }

    /** Real-world clearance time constants (hours) used to bridge the gap between day segments. */
    private static final Map<String, Double> REAL_TAU_H = Map.of(
            "norepinephrine", 0.25, "acetylcholine", 0.25, "dopamine", 0.5, "cortisol", 1.2,
            "serotonin", 3.0, "gabaTone", 2.0, "glutamateTone", 2.0, "ht2aAgonism", 4.0);

    /**
     * As {@link #retarget(Map)}, but first lets {@code elapsedHours} of real time pass: each level relaxes toward
     * its new set-point as x ← x* + (x − x*)·e^(−h/τ), so a stressful morning has mostly cleared by the evening
     * while an event an hour ago still shows.
     */
    public void retarget(Map<String, Double> newSetpoints, double elapsedHours) {
        Neuromodulators fresh = new Neuromodulators();
        fresh.set(newSetpoints);
        for (String n : Neuromodulators.NAMES) setpoints.set(n, fresh.get(n));
        if (elapsedHours > 0)
            for (var e : REAL_TAU_H.entrySet()) {
                double target = setpoints.get(e.getKey()), x = state.get(e.getKey());
                state.set(e.getKey(), target + (x - target) * Math.exp(-elapsedHours / e.getValue()));
            }
        if (newSetpoints.containsKey("adenosine")) state.adenosine = newSetpoints.get("adenosine");
    }

    public Neuromodulators state() { return state; }
    public Effects effects() { return Effects.of(state); }
}
