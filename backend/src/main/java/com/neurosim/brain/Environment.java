package com.neurosim.brain;

import java.util.ArrayList;
import java.util.List;

/**
 * The world the emulated brain lives in: a timeline of events.
 * <ul>
 *   <li>CUE     — a sensory stimulus evoking {@code concept} with strength {@code value}</li>
 *   <li>THREAT  — external danger/pressure of magnitude {@code value}</li>
 *   <li>TASK    — goal-directed demand {@code value} toward {@code goals}; reward when {@code rewardConcepts} ignite</li>
 *   <li>SLEEP   — offline period (sensory gating, hippocampal replay, adenosine clearance)</li>
 * </ul>
 */
public class Environment {
    public enum Type { CUE, THREAT, TASK, SLEEP }

    public record Event(double start, double end, Type type, String concept, double value,
                        List<String> goals, List<String> rewardConcepts) {
        public static Event cue(double s, double e, String concept, double strength) {
            return new Event(s, e, Type.CUE, concept, strength, List.of(), List.of());
        }
        public static Event threat(double s, double e, double level) {
            return new Event(s, e, Type.THREAT, null, level, List.of(), List.of());
        }
        public static Event task(double s, double e, double demand, List<String> goals, List<String> rewards) {
            return new Event(s, e, Type.TASK, null, demand, goals, rewards);
        }
        public static Event sleep(double s, double e) {
            return new Event(s, e, Type.SLEEP, null, 1, List.of(), List.of());
        }
        boolean active(double t) { return t >= start && t < end; }
    }

    public record Snapshot(List<Event> cues, double threat, double taskDemand, List<String> goals,
                           List<String> rewardConcepts, boolean awake, boolean cueOnset) {}

    private final List<Event> events;

    public Environment(List<Event> events) { this.events = new ArrayList<>(events); }

    public Snapshot at(double t, double dt) {
        List<Event> cues = new ArrayList<>();
        double threat = 0, demand = 0;
        List<String> goals = new ArrayList<>(), rewards = new ArrayList<>();
        boolean awake = true, onset = false;
        for (Event e : events) {
            if (!e.active(t)) continue;
            switch (e.type()) {
                case CUE -> { cues.add(e); if (t - e.start() < dt) onset = true; }
                case THREAT -> threat = Math.max(threat, e.value());
                case TASK -> { demand = Math.max(demand, e.value()); goals.addAll(e.goals()); rewards.addAll(e.rewardConcepts()); }
                case SLEEP -> awake = false;
            }
        }
        return new Snapshot(cues, threat, demand, goals, rewards, awake, onset);
    }

    public List<Event> events() { return events; }
}
