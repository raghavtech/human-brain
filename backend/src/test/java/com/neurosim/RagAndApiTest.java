package com.neurosim;

import com.neurosim.rag.HybridRetriever;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Offline-mode tests: the Claude call is disabled so tests never spend money or need credentials. */
@SpringBootTest(properties = "neurosim.ai.enabled=false")
@AutoConfigureMockMvc
class RagAndApiTest {
    @Autowired MockMvc mvc;
    @Autowired com.neurosim.ai.NeuroAdvisor advisor;

    @Test
    void retrievalFindsTheRightDocuments() {
        assertTop("why does stress make me forget things", "stress", "memory");
        assertTop("how does a thought form in the brain", "thought", "neurosim-model");
        assertTop("fear extinction and PTSD relapse", "emotion-fear", "clinical-profiles");
        assertTop("what do psychedelics do to priors", "predictive-coding", "neuromodulators");
        assertTop("caffeine and sleep pressure", "neuromodulators", "sleep");
    }

    private void assertTop(String q, String... acceptable) {
        List<HybridRetriever.Passage> p = advisor.search(q, 3);
        assertEquals(3, p.size());
        assertTrue(List.of(acceptable).contains(p.get(0).docId()), q + " → top doc was " + p.get(0).docId());
    }

    @Test
    void retrievalResultsAreDiverse() {
        List<HybridRetriever.Passage> p = advisor.search("dopamine", 4);
        assertTrue(p.stream().map(x -> x.docId() + x.section()).distinct().count() == 4);
    }

    @Test
    void scenariosEndpointListsLibrary() throws Exception {
        mvc.perform(get("/api/scenarios")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(greaterThan(10))));
    }

    @Test
    void simulateReturnsThoughtsAndMetrics() throws Exception {
        mvc.perform(post("/api/simulate").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scenarioId\":\"baseline_rest\",\"durationSec\":20,\"overrides\":{\"serotonin\":0.6}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thoughts", not(empty())))
                .andExpect(jsonPath("$.metrics.ruminationIndex").isNumber())
                .andExpect(jsonPath("$.regions.PFC", hasSize(greaterThan(100))));
    }

    @Test
    void simulateRejectsBadInput() throws Exception {
        mvc.perform(post("/api/simulate").contentType(MediaType.APPLICATION_JSON).content("{\"scenarioId\":\"nope\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/simulate").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scenarioId\":\"baseline_rest\",\"overrides\":{\"unobtainium\":2}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void askWorksOfflineWithSources() throws Exception {
        mvc.perform(post("/api/ai/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Why did rumination go up?\",\"simulation\":{\"scenarioName\":\"Depression-like\","
                                + "\"metrics\":{\"ruminationIndex\":0.9,\"meanDwellSec\":3.1}}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("offline"))
                .andExpect(jsonPath("$.answer", containsString("Rumination is high")))
                .andExpect(jsonPath("$.sources", hasSize(6)));
    }

    @Test
    void designFallsBackToValidHeuristic() throws Exception {
        mvc.perform(post("/api/ai/design").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Does caffeine fix my thinking after an all-nighter?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.design.scenarioId").value("caffeine_after_sleep_loss"));
    }

    @Test
    void experimentsRun() throws Exception {
        mvc.perform(post("/api/experiments/fear")).andExpect(status().isOk()).andExpect(jsonPath("$.conditions.healthy").exists());
        mvc.perform(post("/api/experiments/column").contentType(MediaType.APPLICATION_JSON).content("{\"durationMs\":500}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.excRateHz").isNumber());
        mvc.perform(post("/api/experiments/perception")).andExpect(status().isOk()).andExpect(jsonPath("$.grid", hasSize(9)));
        mvc.perform(post("/api/experiments/decision")).andExpect(status().isOk()).andExpect(jsonPath("$.conditions.calm.accuracy").isNumber());
        mvc.perform(post("/api/experiments/bandit").contentType(MediaType.APPLICATION_JSON).content("{\"runs\":10}"))
                .andExpect(status().isOk());
    }
}
