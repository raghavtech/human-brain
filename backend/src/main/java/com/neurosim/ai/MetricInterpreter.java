package com.neurosim.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Turns raw simulation metrics into plain-language observations, using reference ranges
 * measured from the baseline_rest / focused_task scenarios. Used both to ground the LLM and
 * as the offline explanation when no LLM is available.
 */
public final class MetricInterpreter {
    private MetricInterpreter() {}

    public static List<String> observations(Map<String, Object> metrics) {
        List<String> o = new ArrayList<>();
        if (metrics == null) return o;
        double rum = num(metrics, "ruminationIndex"), dwell = num(metrics, "meanDwellSec"), blank = num(metrics, "blankFraction");
        double ent = num(metrics, "transitionEntropyBits"), mem = num(metrics, "memoryProbeAccuracy");
        double wm = num(metrics, "meanWorkingMemoryCapacity"), cort = num(metrics, "mean_cortisol"), ne = num(metrics, "mean_norepinephrine");
        Object gf = metrics.get("goalFocus");
        // healthy resting reference across 12 seeds: 8–41% (median 33%); focused task ≈ 2%
        if (rum > 0.5) o.add(String.format("Rumination is high: %.0f%% of the time conscious content was negative (healthy rest ≈ 8–41%%, median 33%%).", rum * 100));
        else if (rum < 0.05) o.add(String.format("Little negative content (rumination index %.2f).", rum));
        if (dwell > 2.5) o.add(String.format("Thoughts were 'sticky': mean dwell %.1f s (baseline ≈ 1.3 s), consistent with reduced adaptation / perseveration.", dwell));
        else if (dwell > 0 && dwell < 0.9) o.add(String.format("Thoughts switched rapidly (mean dwell %.2f s), indicating instability or distractibility.", dwell));
        if (blank > 0.15) o.add(String.format("Frequent lapses: no conscious content %.0f%% of the time (baseline ≈ 8%%).", blank * 100));
        if (gf instanceof Number g) {
            double v = g.doubleValue();
            if (v > 0.85) o.add(String.format("Strong goal maintenance: %.0f%% of task time on goal concepts.", v * 100));
            else if (v < 0.6) o.add(String.format("Goal maintenance failed: only %.0f%% of task time on goal concepts (healthy ≈ 95%%).", v * 100));
        }
        if (ent > 1.4) o.add(String.format("High thought-transition entropy (%.2f bits): less predictable, more loosely associated thought.", ent));
        if (mem < 0.6) o.add(String.format("Episodic memory impaired: cued recall %.0f%% (baseline 100%%).", mem * 100));
        if (wm > 0 && wm < 2.5) o.add(String.format("Working-memory capacity reduced to ≈ %.1f items (healthy ≈ 4).", wm));
        if (cort > 1.4) o.add(String.format("Cortisol elevated (mean %.2f× baseline).", cort));
        if (ne > 1.4) o.add(String.format("Norepinephrine elevated (mean %.2f× baseline), raising gain and vigilance.", ne));
        double dmn = num(metrics, "dmnMinusPfc");
        if (dmn > 0.08) o.add("Default-mode activity exceeded prefrontal activity (internally directed, self-referential state).");
        if (dmn < -0.05) o.add("Prefrontal activity exceeded default-mode activity (externally directed, task-positive state).");
        double f = num(metrics, "dominantCorticalFrequencyHz");
        if (f > 0) o.add(String.format("Dominant cortical rhythm %.1f Hz (%s).", f, band(f)));
        return o;
    }

    private static String band(double f) {
        if (f < 4) return "delta"; if (f < 8) return "theta — slowing typical of sleep pressure or sedation";
        if (f < 13) return "alpha — relaxed wakefulness"; if (f < 30) return "beta — engaged processing"; return "gamma";
    }

    private static double num(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v instanceof Number n ? n.doubleValue() : 0;
    }
}
