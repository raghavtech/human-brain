package com.neurosim.persona;

import com.neurosim.brain.Environment.Event;
import com.neurosim.brain.Scenario;
import com.neurosim.cognition.ConceptWorld;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Turns a {@link Persona} and a {@link Scene} into what the brain engine runs on:
 * <ol>
 *   <li><b>A personal concept world</b> — topics, people, places, foods and every memory become thought units,
 *       linked by co-occurrence inside memories (who was there, where, what was sensed).</li>
 *   <li><b>Chemistry</b> — set-points from personality, then adjusted by daylight (season × hour × weather),
 *       body clock and sleep, temperature, hunger, food, noise, company and activity. Each adjustment is
 *       recorded as a human-readable {@link Factor}.</li>
 *   <li><b>Sensory events</b> — the place, people talking, rain on the window, a smell of food, heat, hunger pangs.</li>
 *   <li><b>Context-dependent recall</b> — memories whose place, people, season, weather, time of day or cues match
 *       the scene get a standing pull (encoding specificity; Godden &amp; Baddeley 1975; Tulving &amp; Thomson 1973).</li>
 * </ol>
 */
public final class PersonaCompiler {
    private PersonaCompiler() {}

    public record Factor(String label, String detail, Map<String, Double> deltas) {}

    /** Every concept a persona brings to mind, as [name, category, description used for embedding]. */
    public static List<String[]> conceptTexts(Persona p) {
        ConceptWorld w = compile(p, null, 60).world();
        Map<String, String> memDesc = new HashMap<>();
        Map<String, String> pn = new HashMap<>(), pl = new HashMap<>();
        if (p.people() != null) p.people().forEach(x -> pn.put(x.id(), x.name()));
        if (p.places() != null) p.places().forEach(x -> pl.put(x.id(), x.name()));
        if (p.memories() != null) for (Persona.Memory m : p.memories()) {
            List<String> parts = new ArrayList<>();
            if (m.people() != null) m.people().forEach(id -> parts.add(pn.getOrDefault(id, id)));
            if (m.place() != null) parts.add(pl.getOrDefault(m.place(), m.place()));
            if (m.concepts() != null) parts.addAll(m.concepts());
            if (m.cues() != null) parts.addAll(m.cues());
            memDesc.put(m.title(), m.title() + ". " + String.join(", ", parts));
        }
        Map<String, String> people = new HashMap<>();
        if (p.people() != null) p.people().forEach(x -> people.put(x.name(), x.name() + ", " + x.relation() + (x.note() == null ? "" : ". " + x.note())));
        List<String[]> out = new ArrayList<>();
        for (int k = 0; k < w.size(); k++) {
            var c = w.get(k);
            String desc = switch (c.category()) {
                case "memory" -> memDesc.getOrDefault(c.name(), c.name());
                case "person" -> people.getOrDefault(c.name(), c.name());
                default -> c.name() + " (" + c.category() + ")";
            };
            out.add(new String[]{c.name(), c.category(), desc});
        }
        return out;
    }

    public record Compiled(ConceptWorld world, double[] contextBias, Scenario scenario, Scene scene,
                           List<Factor> factors, Map<String, List<String>> memoryTriggers,
                           Map<String, Double> setpoints, double daylight, List<String> warnings) {}

    /** Concepts every persona has: the senses and states the environment can put in mind. */
    static final Object[][] ENVIRONMENT = {
            {"rain", "environment", -0.05, 0.2}, {"sunshine", "environment", 0.45, 0.2}, {"snow", "environment", 0.15, 0.2},
            {"storm", "environment", -0.35, 0.3}, {"fog", "environment", -0.1, 0.1}, {"heat", "body", -0.35, 0.5},
            {"cold", "body", -0.35, 0.5}, {"darkness", "environment", -0.25, 0.3}, {"noise", "environment", -0.35, 0.3},
            {"hunger", "body", -0.3, 0.5}, {"tired", "body", -0.35, 0.6}, {"breath", "body", 0.1, 0.5},
            {"heartbeat", "body", -0.1, 0.5}, {"spring", "season", 0.3, 0.2}, {"summer", "season", 0.35, 0.2},
            {"autumn", "season", 0.05, 0.2}, {"winter", "season", -0.15, 0.2},
    };

    private static String weatherConcept(String w) {
        return switch (w == null ? "" : w) {
            case "sunny" -> "sunshine";
            case "rain", "storm", "snow", "fog" -> w;
            default -> null;
        };
    }

    public static Compiled compile(Persona p, Scene raw, double durationSec) {
        return compile(p, raw, durationSec, List.of());
    }

    /** @param extraLinks learned associations [nameA, nameB, weight] (e.g. from {@link SemanticLinker}); kept only if both concepts exist. */
    public static Compiled compile(Persona p, Scene raw, double durationSec, List<Object[]> extraLinks) {
        Scene s = raw == null ? new Scene(null, null, null, null, null, null, null, null, null, null, null, null, null, null).normalized()
                : raw.normalized();
        List<String> warnings = new ArrayList<>();
        Map<String, Object[]> nodes = new LinkedHashMap<>();
        for (Object[] e : ENVIRONMENT) nodes.put((String) e[0], e.clone());
        if (p.concepts() != null)
            for (Persona.Topic t : p.concepts())
                nodes.put(t.name(), new Object[]{t.name(), t.category() == null ? "topic" : t.category(), d(t.valence(), 0), d(t.selfRelevance(), 0.4)});

        Map<String, String> personName = new HashMap<>(), placeName = new HashMap<>();
        Map<String, Persona.Person> people = new HashMap<>();
        if (p.people() != null) for (Persona.Person x : p.people()) {
            personName.put(x.id(), x.name()); people.put(x.id(), x);
            nodes.put(x.name(), new Object[]{x.name(), "person", d(x.valence(), 0.3), 0.6 + 0.3 * d(x.closeness(), 0.5)});
        }
        if (p.places() != null) for (Persona.Place x : p.places()) {
            placeName.put(x.id(), x.name());
            nodes.put(x.name(), new Object[]{x.name(), "place", d(x.valence(), 0), 0.5});
        }
        Map<String, Double> liking = new HashMap<>();
        if (p.foods() != null) for (Persona.Food f : p.foods()) {
            liking.put(f.name(), d(f.liking(), 0));
            nodes.put(f.name(), new Object[]{f.name(), "food", 0.6 * d(f.liking(), 0), 0.3});
        }
        Map<String, String> memoryName = new LinkedHashMap<>();
        List<Persona.Memory> memories = p.memories() == null ? List.of() : p.memories();
        for (Persona.Memory m : memories) {
            String name = m.title();
            if (nodes.containsKey(name)) name = name + " (memory)";
            memoryName.put(m.id(), name);
            nodes.put(name, new Object[]{name, "memory", d(m.valence(), 0), 0.85});
        }
        // anything referenced but not declared becomes a neutral topic (keeps custom personas forgiving)
        Set<String> referenced = new LinkedHashSet<>();
        for (Persona.Memory m : memories) {
            if (m.cues() != null) referenced.addAll(m.cues());
            if (m.concepts() != null) referenced.addAll(m.concepts());
        }
        if (p.workGoals() != null) referenced.addAll(p.workGoals());
        if (p.links() != null) for (List<Object> l : p.links()) if (l.size() >= 2) { referenced.add(String.valueOf(l.get(0))); referenced.add(String.valueOf(l.get(1))); }
        for (String r : referenced)
            if (!nodes.containsKey(r) && !personName.containsKey(r) && !placeName.containsKey(r)) {
                nodes.put(r, new Object[]{r, "topic", 0.0, 0.4});
                warnings.add("'" + r + "' was referenced but not declared; added as a neutral topic");
            }

        // ---- associations ------------------------------------------------------------------
        Map<String, Double> linkW = new LinkedHashMap<>();
        for (Persona.Memory m : memories) {
            String mn = memoryName.get(m.id());
            if (m.people() != null) for (String pid : m.people()) link(linkW, mn, personName.getOrDefault(pid, pid), 0.7, nodes);
            if (m.place() != null) link(linkW, mn, placeName.getOrDefault(m.place(), m.place()), 0.6, nodes);
            if (m.cues() != null) for (String c : m.cues()) link(linkW, mn, c, 0.5, nodes);
            if (m.concepts() != null) for (String c : m.concepts()) link(linkW, mn, c, 0.6, nodes);
            String wc = weatherConcept(m.weather());
            if (wc != null) link(linkW, mn, wc, 0.45, nodes);
            if (m.season() != null) link(linkW, mn, m.season(), 0.3, nodes);
        }
        if (p.links() != null) for (List<Object> l : p.links()) {
            if (l.size() < 2) continue;
            String a = resolve(String.valueOf(l.get(0)), personName, placeName), b = resolve(String.valueOf(l.get(1)), personName, placeName);
            link(linkW, a, b, l.size() > 2 ? ((Number) l.get(2)).doubleValue() : 0.5, nodes);
        }
        if (extraLinks != null) for (Object[] l : extraLinks)
            link(linkW, String.valueOf(l[0]), String.valueOf(l[1]), ((Number) l[2]).doubleValue(), nodes);
        Object[][] nodeArr = nodes.values().toArray(new Object[0][]);
        Object[][] linkArr = linkW.entrySet().stream().map(e -> {
            String[] ab = e.getKey().split("\u0000");
            return new Object[]{ab[0], ab[1], e.getValue()};
        }).toArray(Object[][]::new);
        ConceptWorld world = new ConceptWorld(nodeArr, linkArr, 200, 0.1, (p.id() == null ? "custom" : p.id()).hashCode());

        // ---- chemistry: personality baseline + scene factors ----------------------------------
        Persona.Personality pers = p.personality() == null ? new Persona.Personality(null, null, null, null, null, null) : p.personality();
        Map<String, Double> sp = new LinkedHashMap<>();
        sp.put("serotonin", 1.15 - 0.4 * pers.n());
        sp.put("cortisol", 0.9 + 0.5 * pers.n());
        sp.put("norepinephrine", 0.95 + 0.2 * pers.n());
        sp.put("dopamine", 0.85 + 0.3 * pers.e());
        sp.put("acetylcholine", 0.95 + 0.1 * pers.o());
        double threatSensitivity = 0.6 + 1.2 * pers.n();
        List<Factor> factors = new ArrayList<>();
        factors.add(new Factor("Personality", String.format(Locale.ROOT,
                "Neuroticism %.1f sets threat sensitivity %.2f and a serotonin baseline of %.2f; extraversion %.1f sets dopamine %.2f.",
                pers.n(), threatSensitivity, sp.get("serotonin"), pers.e(), sp.get("dopamine")),
                sp.entrySet().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> e.getValue() - 1.0))));  // vs a typical person (1.0)

        double D = durationSec;
        List<Event> events = new ArrayList<>();

        // daylight (season × hour × weather) → serotonin, scaled by seasonal sensitivity
        double[] sun = switch (s.season()) { case "summer" -> new double[]{5, 21.5}; case "winter" -> new double[]{8, 16.5}; default -> new double[]{6.5, 19}; };
        double h = s.hour();
        double cloud = switch (s.weather()) { case "sunny" -> 1.0; case "snow" -> 0.7; case "cloudy" -> 0.6; case "fog" -> 0.5; case "rain" -> 0.4; default -> 0.25; };
        double daylight = (h > sun[0] && h < sun[1]) ? Math.sin(Math.PI * (h - sun[0]) / (sun[1] - sun[0])) * cloud : 0;
        double seasonal = p.sensitivity("seasonal");
        add(factors, sp, "Daylight", String.format(Locale.ROOT, "Daylight %.0f%% (%s, %02.0f:00, %s); seasonal sensitivity %.1f.",
                daylight * 100, s.season(), Math.floor(h), s.weather(), seasonal), Map.of("serotonin", 0.3 * seasonal * (daylight - 0.45)));
        if (daylight < 0.1 && (h >= 18 || h < 7))
            pulses(events, "darkness", 15, D * 0.6 + 15, 2, 0.25 + 0.2 * seasonal, D);

        // body clock + sleep → adenosine (sleep pressure)
        double need = p.sleepNeedHours() == null ? 8 : p.sleepNeedHours();
        double debt = Math.max(0, need - s.sleepHours()) / need;
        double circadian = (h >= 1 && h < 6) ? 0.3 : (h >= 22 || h < 1) ? 0.15 : (h >= 13 && h < 15.5) ? 0.08 : 0;
        double adenosine = Math.min(0.97, 0.2 + 0.7 * debt + circadian);
        Map<String, Double> sleepD = new LinkedHashMap<>(Map.of("adenosine", adenosine - 0.2));
        if (s.caffeine()) { sleepD.put("adenosine", sleepD.get("adenosine") - 0.25); sleepD.put("norepinephrine", 0.1); }
        add(factors, sp, "Sleep and body clock", String.format(Locale.ROOT, "%.0f h sleep of %.0f needed, %02.0f:00 on the body clock%s.",
                s.sleepHours(), need, Math.floor(h), s.caffeine() ? "; caffeine blocks adenosine" : ""), sleepD);
        sp.put("adenosine", Math.max(0.1, 0.2 + sleepD.get("adenosine")));
        if (sp.get("adenosine") > 0.55) pulses(events, "tired", 12, 22, 2, 0.35, D);

        // temperature
        double heat = Math.max(0, s.temperatureC() - 26) / 10, cold = Math.max(0, 16 - s.temperatureC()) / 12;
        if (heat > 0 || cold > 0) {
            double hs = p.sensitivity("heat"), cs = p.sensitivity("cold");
            add(factors, sp, heat > 0 ? "Heat" : "Cold", String.format(Locale.ROOT, "%.0f °C is %s for them (sensitivity %.1f): arousal and irritability rise.",
                    s.temperatureC(), heat > 0 ? "hot" : "cold", heat > 0 ? hs : cs),
                    Map.of("norepinephrine", 0.25 * (heat * hs + cold * cs), "cortisol", 0.2 * heat * hs + 0.1 * cold * cs));
            pulses(events, heat > 0 ? "heat" : "cold", 7, 16, 2, Math.min(0.8, 0.25 + 0.45 * (heat > 0 ? heat * hs : cold * cs)), D);
        }

        // hunger and food
        double hungerLevel = Math.max(0, Math.min(1, (s.hoursSinceMeal() - 3) / 5));
        if (s.food() != null) hungerLevel *= 0.3;
        if (hungerLevel > 0.1) {
            double hs = p.sensitivity("hunger");
            add(factors, sp, "Hunger", String.format(Locale.ROOT, "%.0f h since eating: hunger %.0f%% (sensitivity %.1f) shortens patience.",
                    s.hoursSinceMeal(), hungerLevel * 100, hs), Map.of("serotonin", -0.1 * hungerLevel * hs, "cortisol", 0.12 * hungerLevel * hs));
            pulses(events, "hunger", 8, 20, 2, 0.2 + 0.5 * hungerLevel * hs, D);
        }
        if (s.food() != null) {
            double like = liking.getOrDefault(s.food(), 0.0);
            if (!nodes.containsKey(s.food())) warnings.add("food '" + s.food() + "' is not in the persona's foods; ignored as a cue");
            else {
                add(factors, sp, "Food", String.format(Locale.ROOT, "Eating or smelling %s (liking %+.1f).", s.food(), like),
                        Map.of("dopamine", 0.12 * like));
                events.add(Event.cue(6, 9, s.food(), 0.5 + 0.3 * Math.abs(like)));
                events.add(Event.cue(D * 0.55, D * 0.55 + 2.5, s.food(), 0.4 + 0.3 * Math.abs(like)));
            }
        }

        // noise
        if (s.noise() > 0.25) {
            double ns = p.sensitivity("noise");
            add(factors, sp, "Noise", String.format(Locale.ROOT, "Noise level %.0f%% (sensitivity %.1f) keeps grabbing attention.", s.noise() * 100, ns),
                    Map.of("norepinephrine", 0.2 * s.noise() * ns));
            pulses(events, "noise", 5, 9, 1.5, 0.45 * s.noise() * (0.5 + ns), D);
        }

        // weather as sensation
        String wc = weatherConcept(s.weather());
        if (wc != null && !wc.equals("sunshine")) pulses(events, wc, 3, 18, 2, s.weather().equals("storm") ? 0.55 : 0.35, D);
        if ("sunshine".equals(wc) && daylight > 0.2) { events.add(Event.cue(10, 12, "sunshine", 0.35)); events.add(Event.cue(D * 0.6, D * 0.6 + 2, "sunshine", 0.3)); }

        // place
        String placeConcept = s.location() == null ? null : placeName.get(s.location());
        if (s.location() != null && placeConcept == null) warnings.add("location '" + s.location() + "' is not one of the persona's places");
        if (placeConcept != null) events.add(Event.cue(0.5, 3.5, placeConcept, 0.6));

        // company
        double social = p.sensitivity("social");
        double comfort = 0, threat = 0;
        List<String> present = new ArrayList<>();
        int i = 0;
        for (String pid : s.people()) {
            Persona.Person who = people.get(pid);
            if (who == null) { warnings.add("person '" + pid + "' is not in the persona"); continue; }
            present.add(who.name());
            double v = d(who.valence(), 0.3), c = d(who.closeness(), 0.5);
            pulses(events, who.name(), 4 + 7 * i, 14, 2, 0.35 + 0.3 * c, D);
            if (v > 0) comfort += 0.08 * v * c; else threat = Math.max(threat, 0.35 * -v * c * (0.5 + social));
            i++;
        }
        if (!present.isEmpty()) {
            Map<String, Double> soc = new LinkedHashMap<>();
            if (comfort > 0) soc.put("serotonin", Math.min(0.15, comfort * (0.5 + pers.a())));
            add(factors, sp, "Company", "With " + String.join(", ", present)
                    + (threat > 0 ? "; someone here feels threatening, so the stress system stays engaged." : "; familiar, safe company lifts mood."), soc);
            if (threat > 0) events.add(Event.threat(1, D, threat));
        } else if ("rest".equals(s.activity()) || "commute".equals(s.activity())) {
            factors.add(new Factor("Alone", "No one else present: the default-mode network is free to wander into memories and the self.", Map.of()));
        }

        // activity
        switch (s.activity()) {
            case "work" -> {
                List<String> goals = p.workGoals() == null ? List.of() : p.workGoals();
                events.add(Event.task(1, D, 0.75, goals, List.of()));
                for (int g = 0; g < goals.size(); g++)              // the job keeps presenting itself
                    pulses(events, goals.get(g), 2 + 5 * g, 15, 2, 0.45, D);
                factors.add(new Factor("Working", "Attention is pulled toward work goals: " + String.join(", ", goals) + ".", Map.of()));
            }
            case "exercise" -> {
                add(factors, sp, "Exercise", "Exercise raises arousal, dopamine and serotonin; breathing and heartbeat come to mind.",
                        Map.of("norepinephrine", 0.15, "dopamine", 0.1, "serotonin", 0.05));
                pulses(events, "breath", 6, 15, 2, 0.4, D);
                pulses(events, "heartbeat", 13, 15, 2, 0.35, D);
            }
            case "social" -> factors.add(new Factor("Socialising", "Conversation keeps attention on the people present.", Map.of()));
            case "meditate" -> {
                events.add(Event.task(1, D, 0.85, List.of("breath"), List.of()));
                events.add(Event.cue(1, 3, "breath", 0.6));
                add(factors, sp, "Meditating", "Attention is anchored on the breath; arousal settles slightly. Mindfulness "
                        + String.format(Locale.ROOT, "%.1f sets how quickly wandering is noticed.", pers.mindful()), Map.of("norepinephrine", -0.08));
            }
            case "commute" -> pulses(events, "noise", 9, 12, 1.5, 0.3, D);
            default -> { }
        }

        // user-defined moments
        for (Scene.SceneEvent e : s.events()) {
            if (e == null || e.concept() == null && !"threat".equals(e.type())) continue;
            double t0 = d(e.t(), 10), len = d(e.duration(), 2), str = d(e.strength(), 0.6);
            if ("threat".equals(e.type())) events.add(Event.threat(t0, t0 + len, str));
            else if (nodes.containsKey(e.concept()) || personName.containsValue(e.concept())) events.add(Event.cue(t0, t0 + len, e.concept(), str));
            else warnings.add("event concept '" + e.concept() + "' is unknown; skipped");
        }

        // after-effects carried in from earlier events of the day (exercise, meals, calls, news)
        for (Scene.Adjustment a : s.adjustments())
            if (a != null && a.deltas() != null) add(factors, sp, a.label(), a.detail() == null ? "" : a.detail(), a.deltas());

        for (Map.Entry<String, Double> e : sp.entrySet()) sp.put(e.getKey(), Math.max(0.05, Math.min(3, e.getValue())));

        // ---- context-dependent recall -----------------------------------------------------------
        double[] bias = new double[world.size()];
        Map<String, List<String>> triggers = new LinkedHashMap<>();
        String tod = s.timeOfDay();
        for (Persona.Memory m : memories) {
            List<String> why = new ArrayList<>();
            double match = 0;
            if (m.place() != null && m.place().equals(s.location())) { match += 1.0; why.add("same place (" + placeConcept + ")"); }
            if (m.people() != null) for (String pid : m.people())
                if (s.people().contains(pid)) { match += 0.7; why.add(personName.getOrDefault(pid, pid) + " is here"); }
            if (s.season().equals(m.season())) { match += 0.35; why.add(s.season()); }
            if (s.weather().equals(m.weather())) { match += 0.45; why.add(s.weather()); }
            if (tod.equals(m.timeOfDay())) { match += 0.2; why.add(tod); }
            if (s.food() != null && ((m.cues() != null && m.cues().contains(s.food())) || (m.concepts() != null && m.concepts().contains(s.food())))) {
                match += 0.8; why.add("the smell/taste of " + s.food());
            }
            if (match > 0) {
                int k = world.id(memoryName.get(m.id()));
                bias[k] = 0.09 * Math.min(match, 2.2) * (0.5 + 0.5 * d(m.intensity(), 0.5));
                triggers.put(memoryName.get(m.id()), why);
            }
        }
        if (placeConcept != null) bias[world.id(placeConcept)] += 0.1;
        for (String pid : s.people()) if (personName.containsKey(pid)) bias[world.id(personName.get(pid))] += 0.12 * d(people.get(pid).closeness(), 0.5);

        Map<String, Double> traits = new LinkedHashMap<>();
        traits.put("attentionTraining", 0.7 + 0.6 * pers.c());
        if (pers.mindful() >= 0.2) traits.put("metaAwareness", 2.0 * pers.mindful());
        Scenario scenario = new Scenario("persona:" + p.id(), p.name(), "persona",
                p.name() + " — " + describe(s, placeConcept, present), Map.copyOf(sp), threatSensitivity, D, events, List.of(), traits);
        return new Compiled(world, bias, scenario, s, factors, triggers, sp, daylight, warnings);
    }

    public static String describe(Scene s, String place, List<String> present) {
        StringBuilder b = new StringBuilder();
        b.append(String.format(Locale.ROOT, "%s, %s, %02d:%02d, %.0f °C", s.season(), s.weather(), (int) Math.floor(s.hour()),
                (int) Math.round((s.hour() % 1) * 60), s.temperatureC()));
        if (place != null) b.append(", at ").append(place);
        b.append(present.isEmpty() ? ", alone" : ", with " + String.join(", ", present));
        b.append(", ").append(s.activity());
        return b.toString();
    }

    private static void pulses(List<Event> ev, String concept, double first, double every, double len, double strength, double D) {
        for (double t = first; t < D; t += every) ev.add(Event.cue(t, Math.min(D, t + len), concept, strength));
    }

    private static void add(List<Factor> factors, Map<String, Double> sp, String label, String detail, Map<String, Double> deltas) {
        deltas.forEach((k, v) -> sp.merge(k, v, Double::sum));
        factors.add(new Factor(label, detail, deltas));
    }

    private static void link(Map<String, Double> lw, String a, String b, double w, Map<String, Object[]> nodes) {
        if (a == null || b == null || a.equals(b) || !nodes.containsKey(a) || !nodes.containsKey(b)) return;
        String key = a.compareTo(b) < 0 ? a + "\u0000" + b : b + "\u0000" + a;
        lw.merge(key, w, Math::max);
    }

    private static String resolve(String ref, Map<String, String> personName, Map<String, String> placeName) {
        return personName.getOrDefault(ref, placeName.getOrDefault(ref, ref));
    }

    private static double d(Double v, double def) { return v == null ? def : v; }
}
