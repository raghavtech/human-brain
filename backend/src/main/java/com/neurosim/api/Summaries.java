package com.neurosim.api;

import com.neurosim.persona.LifeEvent;
import com.neurosim.persona.PersonaSimulator;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Compact, human-readable summaries of runs for the history list (the full result can be replayed from the request). */
final class Summaries {
    private Summaries() {}

    private static final List<String> KEY_METRICS = List.of("positiveFraction", "ruminationIndex", "memoryShare", "goalFocus",
            "mean_serotonin", "mean_cortisol", "mean_norepinephrine");

    @SuppressWarnings("unchecked")
    static Map<String, Object> scene(Map<String, Object> out) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("metrics", pick((Map<String, Object>) out.get("metrics")));
        m.put("themes", names((List<PersonaSimulator.Theme>) out.get("themes"), 5));
        m.put("memories", ((List<PersonaSimulator.MemorySurfaced>) out.get("memoriesSurfaced")).stream().limit(5).map(PersonaSimulator.MemorySurfaced::title).toList());
        return m;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> compare(Map<String, Object> out) {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Double> delta = (Map<String, Double>) out.get("delta");
        Map<String, Object> d = new LinkedHashMap<>();
        for (String k : KEY_METRICS) if (delta.containsKey(k)) d.put(k, round(delta.get(k)));
        m.put("delta", d);
        m.put("memoriesOnlyInB", out.get("memoriesOnlyInB"));
        return m;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> day(Map<String, Object> out) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("metrics", pick((Map<String, Object>) out.get("metrics")));
        m.put("parts", ((List<PersonaSimulator.SegmentSummary>) out.get("segments")).stream().map(s -> {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("label", s.label()); p.put("positive", round(s.positiveShare())); p.put("negative", round(s.negativeShare()));
            p.put("cortisol", round(s.chemistry().getOrDefault("cortisol", 0.0))); p.put("themes", names(s.themes(), 3));
            return p;
        }).toList());
        return m;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> whatIf(Map<String, Object> out) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("events", ((List<LifeEvent>) out.get("events")).stream().map(LifeEvent::label).toList());
        m.put("notes", out.get("notes"));
        m.put("changes", ((List<Map<String, Object>>) out.get("diffs")).stream().filter(d -> !Boolean.TRUE.equals(d.get("beforeChange"))).map(d -> {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("label", d.get("label")); c.put("added", d.get("added"));
            if (d.get("positiveShare") instanceof Double x) c.put("positive", round(x));
            if (d.get("negativeShare") instanceof Double x) c.put("negative", round(x));
            if (d.get("chemistry") instanceof Map<?, ?> ch && ch.get("cortisol") instanceof Double x) c.put("cortisol", round(x));
            return c;
        }).toList());
        return m;
    }

    private static Map<String, Object> pick(Map<String, Object> metrics) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (metrics != null) for (String k : KEY_METRICS) if (metrics.get(k) instanceof Number n) m.put(k, round(n.doubleValue()));
        return m;
    }

    private static List<String> names(List<PersonaSimulator.Theme> themes, int n) {
        return themes == null ? List.of() : themes.stream().limit(n).map(PersonaSimulator.Theme::name).toList();
    }

    private static double round(double x) { return Math.round(x * 1000) / 1000.0; }
}
