package com.neurosim.persona;

import com.neurosim.brain.Brain;
import com.neurosim.brain.Environment.Event;
import com.neurosim.brain.Scenario;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs a persona in a scene (or through a whole day) and explains the result in the persona's own terms:
 * which memories surfaced and what triggered them, who and what occupied the mind, and how the surroundings
 * moved the chemistry.
 */
public final class PersonaSimulator {
    private PersonaSimulator() {}

    public record MemorySurfaced(String title, int times, double seconds, double firstAtSec, double valence,
                                 List<String> triggers, String source) {}

    public record Theme(String name, String category, double share, double valence) {}

    public record SegmentSummary(String label, double start, double end, String sceneDescription, double hour,
                                 double positiveShare, double negativeShare, double memoryShare, List<Theme> themes,
                                 List<MemorySurfaced> memories, Map<String, Double> chemistry, List<String> factors) {}

    private static final List<String> HEAVY = List.of("regions", "bold", "functionalConnectivity", "bandPower", "peakFrequencyHz", "effects");

    public static Map<String, Object> run(Persona persona, Scene scene, double durationSec, long seed, Map<String, Double> overrides) {
        return run(persona, scene, durationSec, seed, overrides, List.of());
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> run(Persona persona, Scene scene, double durationSec, long seed,
                                          Map<String, Double> overrides, List<Object[]> learnedLinks) {
        PersonaCompiler.Compiled c = PersonaCompiler.compile(persona, scene, durationSec, learnedLinks);
        Map<String, Object> out = new Brain(c.scenario(), overrides, seed, c.world(), c.contextBias()).run(durationSec);
        List<Brain.ThoughtEvent> thoughts = (List<Brain.ThoughtEvent>) out.get("thoughts");

        Window w = summarize(thoughts, 0, durationSec, c.memoryTriggers());
        addPersonaMetrics((Map<String, Object>) out.get("metrics"), w);
        trim(out, w.themes);
        out.put("persona", Map.of("id", persona.id() == null ? "custom" : persona.id(), "name", persona.name()));
        out.put("sceneUsed", c.scene());
        out.put("sceneDescription", c.scenario().description());
        out.put("factors", c.factors());
        out.put("setpoints", c.setpoints());
        out.put("daylight", c.daylight());
        out.put("memoriesSurfaced", w.memories);
        out.put("themes", w.themes.stream().limit(12).toList());
        out.put("peopleOnMind", w.people);
        out.put("contextCandidates", c.memoryTriggers());
        out.put("warnings", c.warnings());
        out.put("conceptCount", c.world().size());
        out.put("learnedLinksUsed", learnedLinks == null ? 0 : learnedLinks.size());
        return out;
    }

    /**
     * A day in the life: each segment's scene is compiled, events are laid end to end, and one brain runs through
     * all of them. At each boundary the chemistry retargets and the context pull changes, but the current state
     * carries over — slow chemicals like cortisol take time to settle.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> runDay(Persona persona, Persona.DayPlan day, long seed, List<Object[]> learnedLinks) {
        List<PersonaCompiler.Compiled> compiled = new ArrayList<>();
        List<Event> events = new ArrayList<>();
        List<Brain.Segment> segments = new ArrayList<>();
        List<double[]> windows = new ArrayList<>();
        double offset = 0, prevHour = Double.NaN;
        for (Persona.DaySegment seg : day.segments()) {
            double d = seg.durationSec() == null ? 30 : seg.durationSec();
            PersonaCompiler.Compiled c = PersonaCompiler.compile(persona, seg.scene(), d, learnedLinks);
            compiled.add(c);
            for (Event e : c.scenario().events())
                events.add(new Event(e.start() + offset, e.end() + offset, e.type(), e.concept(), e.value(), e.goals(), e.rewardConcepts()));
            // real hours between the end of the previous part of the day and the start of this one (wraps past midnight)
            double hour = c.scene().hour();
            double gap = Double.isNaN(prevHour) ? 0 : ((hour - prevHour) % 24 + 24) % 24;
            prevHour = hour;
            segments.add(new Brain.Segment(offset, c.setpoints(), c.contextBias(), gap));
            windows.add(new double[]{offset, offset + d});
            offset += d;
        }
        PersonaCompiler.Compiled first = compiled.get(0);
        Scenario sc = new Scenario("persona-day:" + persona.id(), persona.name(), "persona", persona.name() + " — " + day.name(),
                first.setpoints(), first.scenario().threatSensitivity(), offset, events, List.of(), first.scenario().traits());
        Map<String, Object> out = new Brain(sc, null, seed, first.world(), first.contextBias()).withSegments(segments).run(offset);
        List<Brain.ThoughtEvent> thoughts = (List<Brain.ThoughtEvent>) out.get("thoughts");
        double[] time = (double[]) out.get("time");
        Map<String, double[]> nm = (Map<String, double[]>) out.get("neuromodulators");

        List<SegmentSummary> summaries = new ArrayList<>();
        for (int i = 0; i < compiled.size(); i++) {
            PersonaCompiler.Compiled c = compiled.get(i);
            double s = windows.get(i)[0], e = windows.get(i)[1];
            Window w = summarize(thoughts, s, e, c.memoryTriggers());
            Map<String, Double> chem = new LinkedHashMap<>();
            for (String k : List.of("serotonin", "dopamine", "norepinephrine", "cortisol", "adenosine")) {
                double sum = 0; int n = 0;
                for (int j = 0; j < time.length; j++) if (time[j] >= s && time[j] < e) { sum += nm.get(k)[j]; n++; }
                chem.put(k, n == 0 ? 0 : sum / n);
            }
            summaries.add(new SegmentSummary(day.segments().get(i).label(), s, e, c.scenario().description(), c.scene().hour(),
                    w.positive, w.negative, w.memoryShare, w.themes.stream().limit(5).toList(), w.memories,
                    chem, c.factors().stream().map(f -> f.label() + ": " + f.detail()).toList()));
        }
        Window all = summarize(thoughts, 0, offset, Map.of());
        addPersonaMetrics((Map<String, Object>) out.get("metrics"), all);
        trim(out, all.themes);
        out.put("persona", Map.of("id", persona.id() == null ? "custom" : persona.id(), "name", persona.name()));
        out.put("dayName", day.name());
        out.put("segments", summaries);
        out.put("themes", all.themes.stream().limit(12).toList());
        out.put("learnedLinksUsed", learnedLinks == null ? 0 : learnedLinks.size());
        return out;
    }

    // ---------------------------------------------------------------------------------------------------------

    private record Window(List<Theme> themes, List<Theme> people, List<MemorySurfaced> memories,
                          double positive, double negative, double memoryShare, double peopleShare) {}

    /** Time-share of every concept inside [from, to), clipping thoughts that straddle the edges. */
    private static Window summarize(List<Brain.ThoughtEvent> thoughts, double from, double to, Map<String, List<String>> triggers) {
        Map<String, double[]> time = new LinkedHashMap<>();   // concept → [seconds, count, firstAt]
        Map<String, String> category = new LinkedHashMap<>(), source = new LinkedHashMap<>();
        Map<String, Double> valence = new LinkedHashMap<>();
        double conscious = 0, pos = 0, neg = 0;
        for (Brain.ThoughtEvent t : thoughts) {
            double s = Math.max(from, t.start()), e = Math.min(to, t.end());
            if (e <= s) continue;
            double[] a = time.computeIfAbsent(t.concept(), k -> new double[]{0, 0, s});
            a[0] += e - s; a[1] += 1;
            category.put(t.concept(), t.category());
            valence.put(t.concept(), t.valence());
            source.putIfAbsent(t.concept(), t.source());
            conscious += e - s;
            if (t.valence() > 0.3) pos += e - s;
            if (t.valence() < -0.3) neg += e - s;
        }
        List<Theme> themes = new ArrayList<>(), people = new ArrayList<>();
        List<MemorySurfaced> memories = new ArrayList<>();
        double memSec = 0;
        for (var en : time.entrySet()) {
            String name = en.getKey();
            double[] a = en.getValue();
            Theme th = new Theme(name, category.get(name), conscious == 0 ? 0 : a[0] / conscious, valence.get(name));
            themes.add(th);
            if ("person".equals(category.get(name))) people.add(th);
            if ("memory".equals(category.get(name))) {
                memories.add(new MemorySurfaced(name, (int) a[1], a[0], a[2], valence.get(name), triggers.getOrDefault(name, List.of()), source.get(name)));
                memSec += a[0];
            }
        }
        themes.sort(Comparator.comparingDouble(Theme::share).reversed());
        people.sort(Comparator.comparingDouble(Theme::share).reversed());
        memories.sort(Comparator.comparingDouble(MemorySurfaced::seconds).reversed());
        double span = Math.max(1e-9, to - from);
        return new Window(themes, people, memories, pos / span, neg / span,
                conscious == 0 ? 0 : memSec / conscious, people.stream().mapToDouble(Theme::share).sum());
    }

    private static void addPersonaMetrics(Map<String, Object> metrics, Window w) {
        metrics.put("memoryShare", w.memoryShare);
        metrics.put("memoriesSurfaced", (double) w.memories.size());
        metrics.put("contextTriggeredMemories", (double) w.memories.stream().filter(m -> !m.triggers().isEmpty()).count());
        metrics.put("peopleShare", w.peopleShare);
    }

    /** Keep the payload light: the Persona Lab shows thoughts, memories and chemistry, not region-level traces. */
    @SuppressWarnings("unchecked")
    private static void trim(Map<String, Object> out, List<Theme> themes) {
        Map<String, double[]> act = (Map<String, double[]>) out.get("conceptActivity");
        Map<String, double[]> top = new LinkedHashMap<>();
        themes.stream().limit(8).forEach(t -> { if (act.containsKey(t.name())) top.put(t.name(), act.get(t.name())); });
        out.put("conceptActivity", top);
        HEAVY.forEach(out::remove);
    }
}
