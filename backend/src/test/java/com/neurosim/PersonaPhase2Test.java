package com.neurosim;

import com.neurosim.ai.Narrator;
import com.neurosim.neuromod.NeuromodulatorSystem;
import com.neurosim.persona.Persona;
import com.neurosim.persona.PersonaLibrary;
import com.neurosim.persona.PersonaSimulator;
import com.neurosim.persona.SemanticLinker;
import com.neurosim.rag.TextEmbedder;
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

/** Phase 2: day in the life, inner monologue, learned associations. Runs offline (no LLM, no embedder). */
@SpringBootTest(properties = "neurosim.ai.enabled=false")
@AutoConfigureMockMvc
class PersonaPhase2Test {
    @Autowired MockMvc mvc;

    @Test
    void everySamplePersonaHasADay() {
        for (Persona p : PersonaLibrary.list()) {
            assertNotNull(p.days(), p.id());
            assertTrue(p.days().get(0).segments().size() >= 5, p.id());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void aDayRunsAsOneContinuousMindWithASummaryPerPart() {
        Persona maya = PersonaLibrary.get("maya");
        Persona.DayPlan day = maya.days().get(0);
        Map<String, Object> r = PersonaSimulator.runDay(maya, day, 7, List.of());
        List<PersonaSimulator.SegmentSummary> segs = (List<PersonaSimulator.SegmentSummary>) r.get("segments");
        assertEquals(day.segments().size(), segs.size());
        assertEquals(180.0, (Double) r.get("durationSec"), 1e-9);
        for (int i = 1; i < segs.size(); i++) assertEquals(segs.get(i - 1).end(), segs.get(i).start(), 1e-9);
        PersonaSimulator.SegmentSummary dinner = segs.get(1), shift = segs.get(3);
        assertTrue(shift.chemistry().get("cortisol") > dinner.chemistry().get("cortisol"), "the night shift is more stressful than dinner");
        assertTrue(dinner.positiveShare() > shift.positiveShare());
        assertFalse(r.containsKey("regions"), "payload is trimmed");
    }

    @Test
    void chemistryClearsBetweenPartsOfTheDayAccordingToElapsedTime() {
        NeuromodulatorSystem quick = new NeuromodulatorSystem(Map.of("cortisol", 2.0), 1, 1);
        NeuromodulatorSystem slow = new NeuromodulatorSystem(Map.of("cortisol", 2.0), 1, 1);
        quick.retarget(Map.of("cortisol", 1.0), 0.25);
        slow.retarget(Map.of("cortisol", 1.0), 4.0);
        assertTrue(quick.state().cortisol > 1.7, "15 minutes later most cortisol remains");
        assertTrue(slow.state().cortisol < 1.1, "4 hours later it has mostly cleared");
    }

    @Test
    void templateNarrationFollowsTheThoughtsWithoutInventingThings() {
        Narrator.Request req = new Narrator.Request("Maya", "A nurse.", "rainy evening", List.of(
                new Narrator.Thought("Sam", "person", 2.0, "context"),
                new Narrator.Thought("Sam", "person", 1.0, "context"),
                new Narrator.Thought("Making pepper soup with Grandma", "memory", 3.0, "context"),
                new Narrator.Thought("rain", "environment", 1.5, "sensory"),
                new Narrator.Thought("flicker", "topic", 0.2, "associative"),
                new Narrator.Thought("Grandma's funeral", "memory", 2.0, "emotional")), List.of(), 0.5, 0.1, List.of());
        String text = Narrator.template(req);
        assertEquals("I think of Sam. I remember making pepper soup with Grandma. The rain keeps on. I remember Grandma's funeral.", text);
    }

    @Test
    void linkerAddsOnlyUnusuallySimilarPairsAndCapsNeighbours() {
        // fake embedder: concepts mentioning "Grandma" point one way, everything else is spread out
        TextEmbedder fake = new TextEmbedder() {
            public String name() { return "fake"; }
            public double[][] embedDocuments(List<String> texts) {
                int dim = texts.size() + 1;           // one private axis per concept + one shared "Grandma" axis
                double[][] v = new double[texts.size()][];
                for (int i = 0; i < texts.size(); i++) {
                    double[] x = new double[dim];
                    x[i] = 1;
                    if (texts.get(i).contains("Grandma")) x[dim - 1] = 6;
                    v[i] = x;
                }
                return v;
            }
            public double[] embedQuery(String text) { return embedDocuments(List.of(text))[0]; }
        };
        List<SemanticLinker.Learned> links = new SemanticLinker(fake, 2, 2.0, 0.5).learn(PersonaLibrary.get("maya"));
        assertFalse(links.isEmpty());
        // only concepts whose embedded description mentions Grandma (e.g. memories she was in) may be linked
        java.util.Set<String> grandma = new java.util.HashSet<>();
        for (String[] c : com.neurosim.persona.PersonaCompiler.conceptTexts(PersonaLibrary.get("maya")))
            if (c[2].contains("Grandma")) grandma.add(c[0]);
        assertTrue(links.stream().allMatch(l -> grandma.contains(l.a()) && grandma.contains(l.b())), links.toString());
        Map<String, Long> degree = new java.util.HashMap<>();
        links.forEach(l -> { degree.merge(l.a(), 1L, Long::sum); degree.merge(l.b(), 1L, Long::sum); });
        assertTrue(degree.values().stream().allMatch(d -> d <= 2), "at most 2 learned neighbours per concept");
        assertTrue(links.stream().allMatch(l -> l.weight() >= 0.25 && l.weight() <= 0.6));
    }

    @Test
    void api() throws Exception {
        mvc.perform(post("/api/personas/day").contentType(MediaType.APPLICATION_JSON).content("{\"personaId\":\"harold\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.segments", hasSize(6)))
                .andExpect(jsonPath("$.segments[0].label", containsString("Meditation")))
                .andExpect(jsonPath("$.learnedLinksStatus").value("off"));
        mvc.perform(post("/api/personas/day").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personaId\":\"leo\",\"day\":{\"name\":\"x\",\"segments\":[{\"label\":\"a\",\"durationSec\":200}]}}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/personas/narrate").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personaName\":\"Leo\",\"thoughts\":[{\"concept\":\"failing\",\"category\":\"worry\",\"seconds\":3}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("template"))
                .andExpect(jsonPath("$.answer").value("Failing, again."));
        mvc.perform(post("/api/personas/simulate").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"personaId\":\"maya\",\"durationSec\":20,\"learnedLinks\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.learnedLinksStatus", containsString("off")));
        mvc.perform(get("/api/personas")).andExpect(jsonPath("$[0].days", not(empty())));
    }
}
