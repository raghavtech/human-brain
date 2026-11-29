package com.neurosim.api;

import com.neurosim.brain.Brain;
import com.neurosim.brain.Scenario;
import com.neurosim.brain.ScenarioLibrary;
import com.neurosim.cognition.ConceptWorld;
import com.neurosim.experiment.Experiments;
import com.neurosim.mass.Connectome;
import com.neurosim.neuromod.Effects;
import com.neurosim.neuromod.Neuromodulators;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class SimulationController {

    public record SimulateRequest(String scenarioId, Double durationSec, Long seed, Map<String, Double> overrides) {}
    public record CompareRequest(List<String> scenarioIds, Double durationSec, Long seed) {}

    @GetMapping("/scenarios")
    public Collection<Scenario> scenarios() { return ScenarioLibrary.ALL.values(); }

    @GetMapping("/connectome")
    public Map<String, Object> connectome() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("regions", Connectome.REGIONS);
        m.put("weights", Connectome.matrix());
        m.put("delaysMs", Connectome.delaysMs());
        return m;
    }

    @GetMapping("/concepts")
    public Map<String, Object> concepts() {
        ConceptWorld w = new ConceptWorld(0);
        return Map.of("concepts", w.concepts, "associations", w.assoc);
    }

    @GetMapping("/neuromodulators")
    public Map<String, Object> neuromodulators() {
        Neuromodulators n = new Neuromodulators();
        return Map.of("baseline", n.toMap(), "baselineEffects", Effects.of(n));
    }

    /** Preview the functional effects of a chemical profile without running a simulation. */
    @PostMapping("/effects")
    public Effects effects(@RequestBody Map<String, Double> levels) {
        Neuromodulators n = new Neuromodulators();
        try { n.set(levels); } catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage()); }
        return Effects.of(n);
    }

    @PostMapping("/simulate")
    public Map<String, Object> simulate(@RequestBody SimulateRequest req) {
        Scenario s = ScenarioLibrary.ALL.get(req.scenarioId() == null ? "baseline_rest" : req.scenarioId());
        if (s == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown scenario " + req.scenarioId());
        double dur = req.durationSec() == null ? s.defaultDurationSec() : req.durationSec();
        if (dur < 5 || dur > 300) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "durationSec must be in [5, 300]");
        if (req.overrides() != null)
            for (String k : req.overrides().keySet())
                if (!List.of(Neuromodulators.NAMES).contains(k))
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown neuromodulator " + k);
        return new Brain(s, req.overrides(), req.seed() == null ? 7 : req.seed()).run(dur);
    }

    @PostMapping("/compare")
    public Map<String, Object> compare(@RequestBody CompareRequest req) {
        if (req.scenarioIds() == null || req.scenarioIds().isEmpty() || req.scenarioIds().size() > 16)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "provide 1–16 scenarioIds");
        double dur = req.durationSec() == null ? 60 : Math.max(10, Math.min(120, req.durationSec()));
        try {
            return Experiments.compare(req.scenarioIds(), dur, req.seed() == null ? 7 : req.seed());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
