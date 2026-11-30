package com.neurosim.persona;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Something added to, removed from or changed in a person's day or life
 * ("1 hr cardio in the evening", "football is cancelled", "dinner moves to 21:00 and Sam can't come").
 *
 * <p>Placement of additions: {@code hour} (a specific time) or {@code after} (the label of a part of the day it follows).
 * When both are null the kind's usual time is used (dinner 19:00, morning coffee on waking, …).
 * Removals and changes name the part of the day they act on in {@code target}; a change says what changes in {@code change}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LifeEvent(
        String text,         // what the user typed
        String kind,         // see KINDS
        Double hour,         // 0–24
        String after,        // label of the day part this follows
        Double durationMin,
        Double intensity,    // 0–1 (exercise effort, how strong the news is)
        Double valence,      // −1 … +1 (news, calls)
        String person,       // a person id from the persona (or a new person's name)
        String food,         // a food name (existing or new, e.g. "a nutritious dinner")
        String scope,        // day | life
        String label,        // short display label
        String target,       // cancel / change: label of the part of the day it acts on
        PartChange change) { // change: what changes

    public static final List<String> KINDS = List.of(
            "exercise", "walk", "meal", "skip_meal", "caffeine", "skip_caffeine", "call", "visit", "news", "nap", "life",
            "cancel", "change", "custom");

    /** What changes in an existing part of the day. Null fields stay as they were. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PartChange(
            Double hour,                // move it to this time
            List<String> addPeople,     // person ids (or new names) who are now there
            List<String> removePeople,  // person ids who are no longer there
            Boolean alone,              // nobody else there
            String location,            // place id
            String food,
            String weather,
            String activity,
            Double outcome) {           // −1 (goes badly) … +1 (goes well)

        public boolean isEmpty() {
            return hour == null && (addPeople == null || addPeople.isEmpty()) && (removePeople == null || removePeople.isEmpty())
                    && alone == null && location == null && food == null && weather == null && activity == null && outcome == null;
        }
    }

    /** Additions (no target or change). */
    public LifeEvent(String text, String kind, Double hour, String after, Double durationMin, Double intensity, Double valence,
                     String person, String food, String scope, String label) {
        this(text, kind, hour, after, durationMin, intensity, valence, person, food, scope, label, null, null);
    }

    public LifeEvent withPlacement(Double newHour, String newAfter) {
        return new LifeEvent(text, kind, newHour, newAfter, durationMin, intensity, valence, person, food, scope, label, target, change);
    }

    public static LifeEvent cancel(String text, String target, String label) {
        return new LifeEvent(text, "cancel", null, null, null, null, null, null, null, "day", label, target, null);
    }

    public static LifeEvent change(String text, String target, PartChange change, String label) {
        return new LifeEvent(text, "change", null, null, null, null, null, null, null, "day", label, target, change);
    }

    public boolean editsExistingPart() { return "cancel".equals(kind) || "change".equals(kind); }
}
