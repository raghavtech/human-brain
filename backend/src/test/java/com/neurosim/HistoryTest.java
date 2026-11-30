package com.neurosim;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neurosim.persona.PersonaLibrary;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SQLite history: runs are recorded and replayable, kept personas can be run by id, narrations attach to runs. */
@SpringBootTest(properties = "neurosim.ai.enabled=false")
@AutoConfigureMockMvc
class HistoryTest {
    @Autowired MockMvc mvc;
    private final ObjectMapper json = new ObjectMapper();

    private JsonNode body(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void whatIfIsRecordedWithItsEventsSoItCanBeReplayed() throws Exception {
        JsonNode out = body(mvc.perform(post("/api/personas/what-if").contentType(MediaType.APPLICATION_JSON)
                .content("{\"personaId\":\"harold\",\"text\":\"a call from Arthur at 7pm\"}")).andExpect(status().isOk()));
        long runId = out.get("runId").asLong();
        assertTrue(runId > 0);

        JsonNode run = body(mvc.perform(get("/api/history/" + runId)).andExpect(status().isOk()));
        assertEquals("what-if", run.get("kind").asText());
        assertEquals("call", run.at("/request/events/0/kind").asText());
        assertEquals(6, run.at("/request/day/segments").size());

        // replay from the stored request gives the identical result
        JsonNode again = body(mvc.perform(post("/api/personas/what-if").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(run.get("request")))).andExpect(status().isOk()));
        assertEquals(out.get("diffs").toString(), again.get("diffs").toString());

        // a narration stored against the run comes back with it
        mvc.perform(post("/api/personas/narrate?runId=" + runId + "&part=whole").contentType(MediaType.APPLICATION_JSON)
                .content("{\"personaName\":\"Harold\",\"bio\":\"\",\"scene\":\"evening\",\"thoughts\":[{\"concept\":\"Arthur\",\"category\":\"person\",\"seconds\":4}],\"memories\":[],\"facts\":[]}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/history/" + runId)).andExpect(jsonPath("$.narrations", hasSize(1)));
        // the replay is recorded too, as its own run
        mvc.perform(get("/api/history?personaId=harold&kind=what-if")).andExpect(jsonPath("$[0].id").value(again.get("runId").asInt()))
                .andExpect(jsonPath("$[?(@.id == " + runId + ")].narrations").value(contains(1)));

        mvc.perform(delete("/api/history/" + runId)).andExpect(status().isOk());
        mvc.perform(get("/api/history/" + runId)).andExpect(status().isNotFound());
    }

    @Test
    void keptPersonaIsListedAndRunnableById() throws Exception {
        String leo = json.writeValueAsString(PersonaLibrary.get("leo"));
        JsonNode saved = body(mvc.perform(post("/api/personas/saved").contentType(MediaType.APPLICATION_JSON)
                .content("{\"persona\":" + leo + ",\"baseId\":\"leo\",\"note\":\"with evening runs\"}")).andExpect(status().isOk()));
        String id = saved.get("id").asText();
        assertTrue(id.startsWith("saved-"));

        mvc.perform(get("/api/personas")).andExpect(jsonPath("$[?(@.id == '" + id + "')].note").value(contains("with evening runs")));
        mvc.perform(get("/api/personas/" + id)).andExpect(jsonPath("$.name").value("Leo Martins"));
        mvc.perform(post("/api/personas/day").contentType(MediaType.APPLICATION_JSON).content("{\"personaId\":\"" + id + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.runId").isNumber());
        mvc.perform(get("/api/history?personaId=" + id)).andExpect(jsonPath("$[0].kind").value("day"));

        mvc.perform(delete("/api/personas/saved/" + id)).andExpect(status().isOk());
        mvc.perform(get("/api/personas/" + id)).andExpect(status().isNotFound());
    }
}
