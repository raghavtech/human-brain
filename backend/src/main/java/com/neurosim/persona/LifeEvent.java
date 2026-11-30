package com.neurosim.persona;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Something added to a person's day or life ("1 hr cardio in the evening", "a call from Mum", "missed breakfast").
 *
 * <p>Placement: {@code hour} (a specific time) or {@code after} (the label of a part of the day it follows).
 * When both are null the kind's usual time is used (dinner 19:00, morning coffee on waking, …).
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
        String label) {      // short display label

    public static final List<String> KINDS = List.of(
            "exercise", "walk", "meal", "skip_meal", "caffeine", "skip_caffeine", "call", "visit", "news", "nap", "life", "custom");

    public LifeEvent withPlacement(Double newHour, String newAfter) {
        return new LifeEvent(text, kind, newHour, newAfter, durationMin, intensity, valence, person, food, scope, label);
    }
}
