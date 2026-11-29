package com.neurosim.brain;

import java.util.List;
import java.util.Map;

/**
 * A situation to put the brain in: chemistry (neuromodulator set-points), trait parameters,
 * and an environment timeline. {@code expectations} records what the empirical literature
 * predicts, so emulation results can be checked against real brains.
 *
 * <p>{@code traits} are learned, non-chemical properties of the person (defaults in brackets):
 * <ul>
 *   <li>{@code attentionTraining} [1.0] — multiplier on PFC/ACC top-down goal bias (trained attention networks)</li>
 *   <li>{@code metaAwareness} [0.0] — rate of noticing off-task thought during a task; 0 = never notices,
 *       1 = notices after ~4 s, 2 = after ~2 s. On noticing, the thought is released and attention returns to the goal.</li>
 * </ul>
 */
public record Scenario(
        String id,
        String name,
        String category,
        String description,
        Map<String, Double> setpoints,
        double threatSensitivity,
        double defaultDurationSec,
        List<Environment.Event> events,
        List<String> expectations,
        Map<String, Double> traits) {

    public Scenario(String id, String name, String category, String description, Map<String, Double> setpoints,
                    double threatSensitivity, double defaultDurationSec, List<Environment.Event> events, List<String> expectations) {
        this(id, name, category, description, setpoints, threatSensitivity, defaultDurationSec, events, expectations, Map.of());
    }

    public double trait(String name, double defaultValue) {
        return traits == null ? defaultValue : traits.getOrDefault(name, defaultValue);
    }
}
