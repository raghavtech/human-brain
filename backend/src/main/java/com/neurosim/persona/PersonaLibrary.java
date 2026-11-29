package com.neurosim.persona;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Loads the bundled sample personas (classpath:personas/*.json) and validates any persona. */
public final class PersonaLibrary {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static Map<String, Persona> cache;

    private PersonaLibrary() {}

    public static synchronized Map<String, Persona> all() {
        if (cache == null) {
            Map<String, Persona> m = new LinkedHashMap<>();
            try {
                Resource[] rs = new PathMatchingResourcePatternResolver().getResources("classpath:personas/*.json");
                java.util.Arrays.sort(rs, java.util.Comparator.comparing(Resource::getFilename));
                for (Resource r : rs) try (InputStream in = r.getInputStream()) {
                    Persona p = JSON.readValue(in, Persona.class);
                    List<String> errors = validate(p);
                    if (!errors.isEmpty()) throw new IllegalStateException(r.getFilename() + ": " + errors);
                    m.put(p.id(), p);
                }
            } catch (IOException e) {
                throw new IllegalStateException("cannot load personas", e);
            }
            cache = m;
        }
        return cache;
    }

    public static Persona get(String id) { return all().get(id); }

    public static Collection<Persona> list() { return all().values(); }

    /** Hard errors only (missing ids, dangling references, out-of-range values). Empty list = valid. */
    public static List<String> validate(Persona p) {
        List<String> e = new ArrayList<>();
        if (p == null) return List.of("persona is empty");
        if (p.id() == null || p.id().isBlank()) e.add("id is required");
        if (p.name() == null || p.name().isBlank()) e.add("name is required");
        Set<String> people = new HashSet<>(), places = new HashSet<>(), names = new HashSet<>();
        if (p.people() != null) for (Persona.Person x : p.people()) {
            if (x.id() == null || !people.add(x.id())) e.add("person id missing or duplicated: " + x.id());
            if (x.name() == null || !names.add(x.name())) e.add("person name missing or duplicated: " + x.name());
            range(e, "person " + x.id() + " valence", x.valence(), -1, 1);
            range(e, "person " + x.id() + " closeness", x.closeness(), 0, 1);
        }
        if (p.places() != null) for (Persona.Place x : p.places()) {
            if (x.id() == null || !places.add(x.id())) e.add("place id missing or duplicated: " + x.id());
            if (x.name() == null || !names.add(x.name())) e.add("place name missing or duplicated: " + x.name());
            range(e, "place " + x.id() + " valence", x.valence(), -1, 1);
        }
        Set<String> memIds = new HashSet<>();
        if (p.memories() != null) for (Persona.Memory m : p.memories()) {
            if (m.id() == null || !memIds.add(m.id())) e.add("memory id missing or duplicated: " + m.id());
            if (m.title() == null || m.title().isBlank()) e.add("memory " + m.id() + " needs a title");
            range(e, "memory " + m.id() + " valence", m.valence(), -1, 1);
            range(e, "memory " + m.id() + " intensity", m.intensity(), 0, 1);
            if (m.place() != null && !places.contains(m.place())) e.add("memory " + m.id() + " refers to unknown place '" + m.place() + "'");
            if (m.people() != null) for (String pid : m.people())
                if (!people.contains(pid)) e.add("memory " + m.id() + " refers to unknown person '" + pid + "'");
            if (m.season() != null && !Scene.SEASONS.contains(m.season())) e.add("memory " + m.id() + " season must be one of " + Scene.SEASONS);
            if (m.weather() != null && !Scene.WEATHER.contains(m.weather())) e.add("memory " + m.id() + " weather must be one of " + Scene.WEATHER);
        }
        if (p.personality() != null) {
            Persona.Personality t = p.personality();
            for (Object[] f : new Object[][]{{"openness", t.openness()}, {"conscientiousness", t.conscientiousness()},
                    {"extraversion", t.extraversion()}, {"agreeableness", t.agreeableness()}, {"neuroticism", t.neuroticism()},
                    {"mindfulness", t.mindfulness()}})
                range(e, "personality " + f[0], (Double) f[1], 0, 1);
        }
        int size = (p.memories() == null ? 0 : p.memories().size()) + (p.people() == null ? 0 : p.people().size())
                + (p.places() == null ? 0 : p.places().size()) + (p.concepts() == null ? 0 : p.concepts().size());
        if (size > 600) e.add("persona is too large (" + size + " items; limit 600)");
        if (size < 8) e.add("persona needs at least 8 people, places, concepts or memories in total");
        return e;
    }

    private static void range(List<String> e, String what, Double v, double lo, double hi) {
        if (v != null && (v < lo || v > hi)) e.add(what + " must be between " + lo + " and " + hi);
    }
}
