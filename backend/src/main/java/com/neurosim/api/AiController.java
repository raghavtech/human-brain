package com.neurosim.api;

import com.neurosim.ai.NeuroAdvisor;
import com.neurosim.rag.HybridRetriever;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ai")
public class AiController {
    private final NeuroAdvisor advisor;

    public AiController(NeuroAdvisor advisor) { this.advisor = advisor; }

    /** simulation: optional {scenarioName, metrics} summary of the run being discussed. */
    public record AskRequest(String question, Map<String, Object> simulation) {}
    public record DesignRequest(String question) {}

    @GetMapping("/status")
    public Map<String, Object> status() { return advisor.status(); }

    @GetMapping("/search")
    public List<HybridRetriever.Passage> search(@RequestParam String q, @RequestParam(defaultValue = "5") int k) {
        return advisor.search(q, Math.max(1, Math.min(10, k)));
    }

    @PostMapping("/ask")
    public NeuroAdvisor.Answer ask(@RequestBody AskRequest req) {
        if (req.question() == null || req.question().isBlank() || req.question().length() > 4000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "question must be 1–4000 characters");
        return advisor.ask(req.question(), req.simulation());
    }

    @PostMapping("/design")
    public Map<String, Object> design(@RequestBody DesignRequest req) {
        if (req.question() == null || req.question().isBlank() || req.question().length() > 2000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "question must be 1–2000 characters");
        return advisor.design(req.question());
    }
}
