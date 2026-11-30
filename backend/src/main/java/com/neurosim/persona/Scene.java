package com.neurosim.persona;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * The world around the person for one simulated stretch of time. Every field is optional;
 * {@link #normalized()} fills defaults (an ordinary spring afternoon at rest, alone, well slept).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Scene(
        String location,          // a place id from the persona (null = unspecified)
        List<String> people,      // person ids present
        String season,            // spring | summer | autumn | winter
        String weather,           // sunny | cloudy | rain | storm | snow | fog
        Double temperatureC,
        Double hour,              // 0–24, local time
        Double hoursSinceMeal,
        String food,              // a food name from the persona being eaten or smelled (null = none)
        Double noise,             // 0 quiet … 1 very loud
        String activity,          // rest | work | social | exercise | commute | meditate
        Double sleepHours,        // last night
        Boolean caffeine,
        List<SceneEvent> events,    // optional extra moments, e.g. a phone call at 20 s
        List<Adjustment> adjustments) { // chemistry after-effects of earlier events (e.g. evening cardio → calmer later)

    /** Keeps older callers (13 fields) working. */
    public Scene(String location, List<String> people, String season, String weather, Double temperatureC, Double hour,
                 Double hoursSinceMeal, String food, Double noise, String activity, Double sleepHours, Boolean caffeine,
                 List<SceneEvent> events) {
        this(location, people, season, weather, temperatureC, hour, hoursSinceMeal, food, noise, activity, sleepHours, caffeine, events, null);
    }

    /** A labelled, explainable shift of neuromodulator set-points (added to the scene's factors). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Adjustment(String label, String detail, java.util.Map<String, Double> deltas) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SceneEvent(Double t, Double duration, String type, String concept, Double strength) {}

    public static final List<String> SEASONS = List.of("spring", "summer", "autumn", "winter");
    public static final List<String> WEATHER = List.of("sunny", "cloudy", "rain", "storm", "snow", "fog");
    public static final List<String> ACTIVITIES = List.of("rest", "work", "social", "exercise", "commute", "meditate");

    public Scene normalized() {
        return new Scene(
                location,
                people == null ? List.of() : people,
                season != null && SEASONS.contains(season) ? season : "spring",
                weather != null && WEATHER.contains(weather) ? weather : "cloudy",
                temperatureC == null ? 20.0 : Math.max(-30, Math.min(50, temperatureC)),
                hour == null ? 15.0 : ((hour % 24) + 24) % 24,
                hoursSinceMeal == null ? 2.0 : Math.max(0, Math.min(24, hoursSinceMeal)),
                food == null || food.isBlank() ? null : food,
                noise == null ? 0.2 : Math.max(0, Math.min(1, noise)),
                activity != null && ACTIVITIES.contains(activity) ? activity : "rest",
                sleepHours == null ? 8.0 : Math.max(0, Math.min(14, sleepHours)),
                caffeine != null && caffeine,
                events == null ? List.of() : events,
                adjustments == null ? List.of() : adjustments);
    }

    /** morning 5–11, afternoon 12–16, evening 17–21, night 22–4 */
    public String timeOfDay() {
        double h = hour == null ? 15 : hour;
        if (h >= 5 && h < 12) return "morning";
        if (h >= 12 && h < 17) return "afternoon";
        if (h >= 17 && h < 22) return "evening";
        return "night";
    }
}
