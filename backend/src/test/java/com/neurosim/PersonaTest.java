package com.neurosim;

import com.neurosim.persona.Persona;
import com.neurosim.persona.PersonaCompiler;
import com.neurosim.persona.PersonaLibrary;
import com.neurosim.persona.PersonaSimulator;
import com.neurosim.persona.Scene;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "neurosim.ai.enabled=false")
@AutoConfigureMockMvc
class PersonaTest {
    @Autowired MockMvc mvc;

    private static Scene scene(String location, List<String> people, String season, String weather, double temp, double hour,
                               double meal, String food, String activity) {
        return new Scene(location, people, season, weather, temp, hour, meal, food, 0.2, activity, 8.0, false, List.of());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> metrics(Map<String, Object> run) { return (Map<String, Object>) run.get("metrics"); }

    private static double avg(Persona p, Scene s, String metric) {
        double sum = 0;
        for (long seed : new long[]{7, 11, 23}) sum += ((Number) metrics(PersonaSimulator.run(p, s, 60, seed, null)).get(metric)).doubleValue();
        return sum / 3;
    }

    @SuppressWarnings("unchecked")
    private static List<String> memories(Map<String, Object> run) {
        return ((List<PersonaSimulator.MemorySurfaced>) run.get("memoriesSurfaced")).stream().map(PersonaSimulator.MemorySurfaced::title).toList();
    }

    @Test
    void samplePersonasAreCompleteAndClean() {
        assertEquals(List.of("harold", "leo", "maya"), PersonaLibrary.list().stream().map(Persona::id).sorted().toList());
        for (Persona p : PersonaLibrary.list()) {
            assertTrue(PersonaLibrary.validate(p).isEmpty(), p.id() + " invalid: " + PersonaLibrary.validate(p));
            assertTrue(p.memories().size() >= 25 && p.people().size() >= 8 && p.places().size() >= 8 && p.scenes().size() >= 5, p.id());
            for (Persona.ScenePreset sp : p.scenes())
                assertEquals(List.of(), PersonaCompiler.compile(p, sp.scene(), 60).warnings(), p.id() + " / " + sp.name());
        }
    }

    @Test
    void placeAndCompanyBringBackMatchingMemories() {
        Persona maya = PersonaLibrary.get("maya");
        Scene kitchen = scene("grandmas_kitchen", List.of(), "autumn", "rain", 15, 19, 1, "pepper soup", "rest");
        int hits = 0;
        for (long seed : new long[]{7, 11, 23}) {
            List<String> m = memories(PersonaSimulator.run(maya, kitchen, 60, seed, null));
            if (m.contains("Making pepper soup with Grandma") || m.contains("Rain on Grandma's tin roof")) hits++;
        }
        assertTrue(hits >= 2, "Grandma's kitchen in autumn rain should bring back Grandma memories");
        List<String> icu = memories(PersonaSimulator.run(maya, scene("icu", List.of("derek"), "winter", "cloudy", 21, 3, 4, null, "work"), 60, 7, null));
        assertTrue(icu.stream().anyMatch(t -> t.contains("Derek") || t.contains("dose") || t.contains("Mr Hale")), "ICU with Derek → work memories: " + icu);
    }

    @Test
    void environmentChangesTheMind() {
        Persona maya = PersonaLibrary.get("maya");
        Scene home = maya.scenes().get(0).scene(), shift = maya.scenes().get(1).scene();
        assertTrue(avg(maya, shift, "ruminationIndex") > avg(maya, home, "ruminationIndex") + 0.15);
        assertTrue(avg(maya, home, "positiveFraction") > avg(maya, shift, "positiveFraction") + 0.4);
    }

    @Test
    void criticalCompanyRaisesRumination() {
        Persona maya = PersonaLibrary.get("maya");
        Scene withSam = scene("flat", List.of("sam"), "spring", "cloudy", 20, 18, 2, null, "rest");
        Scene withDerek = scene("flat", List.of("derek"), "spring", "cloudy", 20, 18, 2, null, "rest");
        assertTrue(avg(maya, withDerek, "ruminationIndex") > avg(maya, withSam, "ruminationIndex"));
    }

    @Test
    void daylightHungerAndSleepMoveChemistry() {
        Persona maya = PersonaLibrary.get("maya");
        var winterNight = PersonaCompiler.compile(maya, scene(null, List.of(), "winter", "rain", 5, 18, 2, null, "rest"), 60);
        var summerDay = PersonaCompiler.compile(maya, scene(null, List.of(), "summer", "sunny", 22, 13, 2, null, "rest"), 60);
        assertTrue(winterNight.setpoints().get("serotonin") < summerDay.setpoints().get("serotonin"), "less daylight → less serotonin");
        var hungry = PersonaCompiler.compile(maya, scene(null, List.of(), "spring", "cloudy", 20, 15, 10, null, "rest"), 60);
        assertTrue(hungry.factors().stream().anyMatch(f -> f.label().equals("Hunger")));
        var tired = PersonaCompiler.compile(maya, new Scene(null, null, null, null, null, 3.0, null, null, null, null, 4.0, false, null), 60);
        assertTrue(tired.setpoints().get("adenosine") > 0.6, "4 h sleep at 3 a.m. → high sleep pressure");
    }

    @Test
    void mindfulPersonaNoticesWanderingWhenMeditating() {
        Persona harold = PersonaLibrary.get("harold");
        Map<String, Object> m = metrics(PersonaSimulator.run(harold, harold.scenes().get(2).scene(), 60, 7, null));
        assertTrue(((Number) m.get("mindWanderingCaughtPerMin")).doubleValue() > 0);
    }

    @Test
    void validationCatchesBrokenReferences() {
        Persona broken = new Persona("x", "X", 30, null, null, null, null, null, null, null, null,
                List.of(new Persona.Person("a", "A", "friend", 0.5, 0.5, null)), List.of(), List.of(),
                List.of(new Persona.Memory("m1", "Something", 20, 0.2, 0.5, List.of("ghost"), "nowhere", "monsoon", null, null, null, null)),
                null, null, null);
        List<String> e = PersonaLibrary.validate(broken);
        assertTrue(e.stream().anyMatch(s -> s.contains("unknown person 'ghost'")));
        assertTrue(e.stream().anyMatch(s -> s.contains("unknown place 'nowhere'")));
        assertTrue(e.stream().anyMatch(s -> s.contains("season")));
    }

    @Test
    void api() throws Exception {
        mvc.perform(get("/api/personas")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(3)));
        mvc.perform(get("/api/personas/maya")).andExpect(status().isOk()).andExpect(jsonPath("$.memories", hasSize(30)));
        mvc.perform(get("/api/personas/nobody")).andExpect(status().isNotFound());
        mvc.perform(post("/api/personas/simulate").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personaId\":\"leo\",\"durationSec\":30,\"scene\":{\"location\":\"farm\",\"people\":[\"avo\"],\"season\":\"summer\",\"weather\":\"sunny\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memoriesSurfaced", not(empty())))
                .andExpect(jsonPath("$.factors", not(empty())))
                .andExpect(jsonPath("$.metrics.memoryShare").isNumber());
        mvc.perform(post("/api/personas/compare").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personaId\":\"maya\",\"durationSec\":30,\"sceneA\":{\"location\":\"flat\",\"people\":[\"sam\"]},\"sceneB\":{\"location\":\"icu\",\"activity\":\"work\"}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.delta.ruminationIndex").isNumber());
        mvc.perform(post("/api/personas/simulate").contentType(MediaType.APPLICATION_JSON).content("{\"personaId\":\"maya\",\"durationSec\":500}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/personas/validate").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"persona\":{\"id\":\"z\",\"name\":\"Z\",\"memories\":[{\"id\":\"m\",\"title\":\"t\",\"people\":[\"nobody\"]}]}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(false));
    }
}
