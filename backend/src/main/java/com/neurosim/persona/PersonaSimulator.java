package com.neurosim.persona;

import com.neurosim.brain.Brain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs a persona in a scene and explains the result in the persona's own terms:
 * which memories surfaced and what triggered them, who and what occupied the mind, and how the
 * surroundings moved the chemistry.
 */
public final class PersonaSimulator {
    private PersonaSimulator() {}

    public record MemorySurfaced(String title, int times, double seconds, double firstAtSec, double valence,
                                 List<String> triggers, String source) {}

    public record Theme(String name, String category, double share, double valence) {}

    @SuppressWarnings("unchecked")
    public static Map<String, Object> run(Persona persona, Scene scene, double durationSec, long seed,
                                          Map<String, Double> overrides) {
        PersonaCompiler.Compiled c = PersonaCompiler.compile(persona, scene, durationSec);
        Map<String, Object> out = new Brain(c.scenario(), overrides, seed, c.world(), c.contextBias()).run(durationSec);

        List<Brain.ThoughtEvent> thoughts = (List<Brain.ThoughtEvent>) out.get("thoughts");
        Map<String, double[]> time = new LinkedHashMap<>();       // concept → [seconds, count, firstAt]
        Map<String, String> category = new LinkedHashMap<>(), source = new LinkedHashMap<>();
        Map<String, Double> valence = new LinkedHashMap<>();
        for (Brain.ThoughtEvent t : thoughts) {
            double[] a = time.computeIfAbsent(t.concept(), k -> new double[]{0, 0, t.start()});
            a[0] += t.end() - t.start();
            a[1] += 1;
            category.put(t.concept(), t.category());
            valence.put(t.concept(), t.valence());
            source.putIfAbsent(t.concept(), t.source());
        }
        double conscious = time.values().stream().mapToDouble(a -> a[0]).sum();

        List<MemorySurfaced> memories = new ArrayList<>();
        List<Theme> themes = new ArrayList<>(), people = new ArrayList<>();
        for (var e : time.entrySet()) {
            String name = e.getKey();
            double[] a = e.getValue();
            double share = conscious == 0 ? 0 : a[0] / conscious;
            Theme th = new Theme(name, category.get(name), share, valence.get(name));
            themes.add(th);
            if ("person".equals(category.get(name))) people.add(th);
            if ("memory".equals(category.get(name)))
                memories.add(new MemorySurfaced(name, (int) a[1], a[0], a[2], valence.get(name),
                        c.memoryTriggers().getOrDefault(name, List.of()), source.get(name)));
        }
        themes.sort(Comparator.comparingDouble(Theme::share).reversed());
        people.sort(Comparator.comparingDouble(Theme::share).reversed());
        memories.sort(Comparator.comparingDouble(MemorySurfaced::seconds).reversed());

        Map<String, Object> metrics = (Map<String, Object>) out.get("metrics");
        double memSec = memories.stream().mapToDouble(MemorySurfaced::seconds).sum();
        metrics.put("memoryShare", conscious == 0 ? 0 : memSec / conscious);
        metrics.put("memoriesSurfaced", (double) memories.size());
        metrics.put("contextTriggeredMemories", (double) memories.stream().filter(m -> !m.triggers().isEmpty()).count());
        double peopleSec = people.stream().mapToDouble(t -> t.share()).sum();
        metrics.put("peopleShare", peopleSec);

        // keep the payload light: only the most active concept traces are returned
        Map<String, double[]> act = (Map<String, double[]>) out.get("conceptActivity");
        Map<String, double[]> top = new LinkedHashMap<>();
        themes.stream().limit(8).forEach(t -> { if (act.containsKey(t.name())) top.put(t.name(), act.get(t.name())); });
        out.put("conceptActivity", top);
        // the Persona Lab shows thoughts, memories and chemistry; region-level traces stay in the Brain states view
        for (String k : List.of("regions", "bold", "functionalConnectivity", "bandPower", "peakFrequencyHz", "effects"))
            out.remove(k);

        out.put("persona", Map.of("id", persona.id() == null ? "custom" : persona.id(), "name", persona.name()));
        out.put("sceneUsed", c.scene());
        out.put("sceneDescription", c.scenario().description());
        out.put("factors", c.factors());
        out.put("setpoints", c.setpoints());
        out.put("daylight", c.daylight());
        out.put("memoriesSurfaced", memories);
        out.put("themes", themes.stream().limit(12).toList());
        out.put("peopleOnMind", people);
        out.put("contextCandidates", c.memoryTriggers());
        out.put("warnings", c.warnings());
        out.put("conceptCount", c.world().size());
        return out;
    }
}
