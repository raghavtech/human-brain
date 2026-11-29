package com.neurosim.api;

import com.neurosim.experiment.Experiments;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/experiments")
public class ExperimentController {

    private static final Map<String, Map<String, Double>> DEFAULT_PROFILES = new LinkedHashMap<>();
    static {
        DEFAULT_PROFILES.put("healthy", Map.of());
        DEFAULT_PROFILES.put("acute stress", Map.of("norepinephrine", 1.8, "cortisol", 1.6));
        DEFAULT_PROFILES.put("chronic stress", Map.of("cortisol", 2.4, "serotonin", 0.7, "norepinephrine", 1.6));
    }

    public record FearRequest(Map<String, Map<String, Double>> profiles, Integer acquisitionTrials, Integer extinctionTrials, Double delayDays) {}
    public record BanditRequest(double[] dopamineLevels, Integer trials, Integer runs, Long seed) {}
    public record PerceptionRequest(double[] sensoryPrecisions, double[] priorPrecisions, Long seed) {}
    public record ColumnRequest(Map<String, Double> neuromodulators, Double durationMs, Integer nExc, Integer nInh,
                                Double thalamicDrive, Boolean stdp, Long seed) {}
    public record DecisionRequest(Map<String, Map<String, Double>> profiles, Integer trials, Long seed) {}

    @PostMapping("/fear")
    public Map<String, Object> fear(@RequestBody(required = false) FearRequest r) {
        r = r == null ? new FearRequest(null, null, null, null) : r;
        return Experiments.fearConditioning(r.profiles() == null || r.profiles().isEmpty() ? DEFAULT_PROFILES : r.profiles(),
                bound(r.acquisitionTrials(), 10, 1, 50), bound(r.extinctionTrials(), 20, 1, 100),
                r.delayDays() == null ? 7 : Math.max(0, Math.min(60, r.delayDays())));
    }

    @PostMapping("/bandit")
    public Map<String, Object> bandit(@RequestBody(required = false) BanditRequest r) {
        r = r == null ? new BanditRequest(null, null, null, null) : r;
        double[] da = r.dopamineLevels() == null || r.dopamineLevels().length == 0 ? new double[]{0.5, 1.0, 1.5} : r.dopamineLevels();
        if (da.length > 6) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "at most 6 dopamine levels");
        return Experiments.dopamineBandit(da, bound(r.trials(), 200, 20, 1000), bound(r.runs(), 100, 1, 500),
                r.seed() == null ? 1 : r.seed());
    }

    @PostMapping("/perception")
    public Map<String, Object> perception(@RequestBody(required = false) PerceptionRequest r) {
        r = r == null ? new PerceptionRequest(null, null, null) : r;
        double[] s = r.sensoryPrecisions() == null ? new double[]{0.25, 1, 4} : r.sensoryPrecisions();
        double[] p = r.priorPrecisions() == null ? new double[]{0.25, 1, 4} : r.priorPrecisions();
        if (s.length * p.length > 49) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "grid too large");
        for (double v : s) if (v <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "precisions must be > 0");
        for (double v : p) if (v <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "precisions must be > 0");
        return Experiments.perception(s, p, r.seed() == null ? 3 : r.seed());
    }

    @PostMapping("/column")
    public Map<String, Object> column(@RequestBody(required = false) ColumnRequest r) {
        r = r == null ? new ColumnRequest(null, null, null, null, null, null, null) : r;
        double dur = r.durationMs() == null ? 1000 : Math.max(200, Math.min(5000, r.durationMs()));
        return Experiments.corticalColumn(r.neuromodulators() == null ? Map.of() : r.neuromodulators(), dur,
                bound(r.nExc(), 400, 40, 1600), bound(r.nInh(), 100, 10, 400),
                r.thalamicDrive() == null ? 1.0 : Math.max(0, Math.min(3, r.thalamicDrive())),
                r.stdp() != null && r.stdp(), r.seed() == null ? 1 : r.seed());
    }

    @PostMapping("/decision")
    public Map<String, Object> decision(@RequestBody(required = false) DecisionRequest r) {
        r = r == null ? new DecisionRequest(null, null, null) : r;
        Map<String, Map<String, Double>> profiles = r.profiles();
        if (profiles == null || profiles.isEmpty()) {
            profiles = new LinkedHashMap<>();
            profiles.put("calm", Map.of("norepinephrine", 0.9));
            profiles.put("alert", Map.of("norepinephrine", 1.2, "acetylcholine", 1.3));
            profiles.put("panicked", Map.of("norepinephrine", 2.2, "cortisol", 2.0));
            profiles.put("sleep deprived", Map.of("adenosine", 0.95));
        }
        return Experiments.decision(profiles, bound(r.trials(), 1000, 50, 5000), r.seed() == null ? 5 : r.seed());
    }

    private static int bound(Integer v, int def, int lo, int hi) { return v == null ? def : Math.max(lo, Math.min(hi, v)); }
}
