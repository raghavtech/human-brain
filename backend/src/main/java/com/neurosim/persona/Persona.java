package com.neurosim.persona;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;

/**
 * A (fictional) person: who they are, the people and places in their life, what they like,
 * and the memories that make up their history. Loaded from JSON (resources/personas/*.json)
 * or supplied inline by a user. All numbers are on intuitive scales:
 * valence −1 (painful) … +1 (joyful); closeness, intensity, traits and sensitivities 0 … 1.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Persona(
        String id,
        String name,
        Integer age,
        String occupation,
        String home,
        String bio,
        Personality personality,
        Map<String, Double> sensitivities,   // seasonal, heat, cold, noise, hunger, social
        Double sleepNeedHours,
        List<String> workGoals,              // concepts the person focuses on when working
        List<Topic> concepts,
        List<Person> people,
        List<Place> places,
        List<Food> foods,
        List<Memory> memories,
        List<List<Object>> links,            // extra associations: [nameA, nameB, weight]
        List<ScenePreset> scenes,
        List<DayPlan> days) {                // "a day in the life": scenes run back to back as one continuous mind

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Personality(Double openness, Double conscientiousness, Double extraversion,
                              Double agreeableness, Double neuroticism, Double mindfulness) {
        public double o() { return v(openness); }
        public double c() { return v(conscientiousness); }
        public double e() { return v(extraversion); }
        public double a() { return v(agreeableness); }
        public double n() { return v(neuroticism); }
        public double mindful() { return mindfulness == null ? 0 : mindfulness; }
        private static double v(Double d) { return d == null ? 0.5 : d; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Topic(String name, String category, Double valence, Double selfRelevance) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Person(String id, String name, String relation, Double valence, Double closeness, String note) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Place(String id, String name, String kind, Double valence, String note) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Food(String name, Double liking) {}

    /** One autobiographical memory; its context (place, people, season, weather, cues) is what can bring it back. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Memory(String id, String title, Integer age, Double valence, Double intensity,
                         List<String> people, String place, String season, String weather, String timeOfDay,
                         List<String> cues, List<String> concepts) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScenePreset(String name, String description, Scene scene) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DayPlan(String name, String description, List<DaySegment> segments) {}

    /** One part of a day; {@code durationSec} is the slice of thought sampled from that part (not its real length). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DaySegment(String label, Double durationSec, Scene scene) {}

    public double sensitivity(String key) {
        return sensitivities == null ? 0.5 : sensitivities.getOrDefault(key, 0.5);
    }
}
