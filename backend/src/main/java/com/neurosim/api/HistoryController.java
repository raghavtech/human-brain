package com.neurosim.api;

import com.neurosim.store.HistoryStore;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/** Run history kept in the local SQLite database. */
@RestController
@RequestMapping("/api/history")
public class HistoryController {
    private final HistoryStore store;

    public HistoryController(HistoryStore store) { this.store = store; }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false) String personaId, @RequestParam(required = false) String kind,
                                          @RequestParam(defaultValue = "50") int limit) {
        return store.listRuns(personaId, kind, limit);
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() { return store.stats(); }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable long id) {
        Map<String, Object> run = store.getRun(id);
        if (run == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no run " + id);
        return run;
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable long id) {
        if (!store.deleteRun(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no run " + id);
        return Map.of("deleted", id);
    }

    @DeleteMapping
    public Map<String, Object> clear(@RequestParam(required = false) String personaId) {
        return Map.of("deleted", store.clearRuns(personaId));
    }
}
