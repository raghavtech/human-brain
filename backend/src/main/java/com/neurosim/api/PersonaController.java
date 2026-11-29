package com.neurosim.api;

import com.neurosim.persona.Persona;
import com.neurosim.persona.PersonaCompiler;
import com.neurosim.persona.PersonaLibrary;
import com.neurosim.persona.PersonaSimulator;
import com.neurosim.persona.Scene;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Persona Lab: run a (fictional) person through scenes and see how their thoughts change. */
@RestController
@RequestMapping("/api/personas")
public class PersonaController {

    /** Either {@code personaId} (a bundled sample) or an inline {@code persona} (custom JSON, never stored). */
    public record SimulateRequest(String personaId, Persona persona, Scene scene, Double durationSec, Long seed,
                                  Map<String, Double> overrides) {}
    public record CompareRequest(String personaId, Persona persona, Scene sceneA, Scene sceneB, String labelA, String labelB,
                                 Double durationSec, Long seed) {}
    public record ValidateRequest(Persona persona) {}

    @GetMapping
    public List<Map<String, Object>> list() {
        return PersonaLibrary.list().stream().map(PersonaController::summary).toList();
    }

    @GetMapping("/{id}")
    public Persona get(@PathVariable String id) {
        Persona p = PersonaLibrary.get(id);
        if (p == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no persona '" + id + "'");
        return p;
    }

    @PostMapping("/simulate")
    public Map<String, Object> simulate(@RequestBody SimulateRequest r) {
        Persona p = resolve(r.personaId(), r.persona());
        return PersonaSimulator.run(p, r.scene(), duration(r.durationSec()), r.seed() == null ? 7 : r.seed(), r.overrides());
    }

    @PostMapping("/compare")
    @SuppressWarnings("unchecked")
    public Map<String, Object> compare(@RequestBody CompareRequest r) {
        Persona p = resolve(r.personaId(), r.persona());
        double d = duration(r.durationSec());
        long seed = r.seed() == null ? 7 : r.seed();
        Map<String, Object> a = PersonaSimulator.run(p, r.sceneA(), d, seed, null);
        Map<String, Object> b = PersonaSimulator.run(p, r.sceneB(), d, seed, null);
        Map<String, Object> ma = (Map<String, Object>) a.get("metrics"), mb = (Map<String, Object>) b.get("metrics");
        Map<String, Double> delta = new LinkedHashMap<>();
        for (String k : ma.keySet())
            if (ma.get(k) instanceof Number x && mb.get(k) instanceof Number y) delta.put(k, y.doubleValue() - x.doubleValue());
        Set<String> memA = titles(a), memB = titles(b);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("labelA", r.labelA() == null ? "Scene A" : r.labelA());
        out.put("labelB", r.labelB() == null ? "Scene B" : r.labelB());
        out.put("a", a);
        out.put("b", b);
        out.put("delta", delta);
        out.put("memoriesOnlyInA", memA.stream().filter(t -> !memB.contains(t)).toList());
        out.put("memoriesOnlyInB", memB.stream().filter(t -> !memA.contains(t)).toList());
        out.put("memoriesInBoth", memA.stream().filter(memB::contains).toList());
        return out;
    }

    @PostMapping("/validate")
    public Map<String, Object> validate(@RequestBody ValidateRequest r) {
        List<String> errors = PersonaLibrary.validate(r.persona());
        List<String> warnings = new ArrayList<>();
        if (errors.isEmpty()) warnings.addAll(PersonaCompiler.compile(r.persona(), null, 60).warnings());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("valid", errors.isEmpty());
        out.put("errors", errors);
        out.put("warnings", warnings);
        if (r.persona() != null) out.put("summary", summary(r.persona()));
        return out;
    }

    private static Persona resolve(String id, Persona inline) {
        if (inline != null) {
            List<String> errors = PersonaLibrary.validate(inline);
            if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid persona: " + String.join("; ", errors));
            return inline;
        }
        Persona p = id == null ? null : PersonaLibrary.get(id);
        if (p == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "provide a known personaId or an inline persona");
        return p;
    }

    private static double duration(Double d) {
        double v = d == null ? 60 : d;
        if (v < 10 || v > 180) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "durationSec must be in [10, 180]");
        return v;
    }

    @SuppressWarnings("unchecked")
    private static Set<String> titles(Map<String, Object> run) {
        return ((List<PersonaSimulator.MemorySurfaced>) run.get("memoriesSurfaced")).stream()
                .map(PersonaSimulator.MemorySurfaced::title).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    private static Map<String, Object> summary(Persona p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.id());
        m.put("name", p.name());
        m.put("age", p.age());
        m.put("occupation", p.occupation());
        m.put("bio", p.bio());
        m.put("people", p.people() == null ? 0 : p.people().size());
        m.put("places", p.places() == null ? 0 : p.places().size());
        m.put("memories", p.memories() == null ? 0 : p.memories().size());
        m.put("scenes", p.scenes() == null ? List.of() : p.scenes().stream().map(Persona.ScenePreset::name).toList());
        return m;
    }
}
