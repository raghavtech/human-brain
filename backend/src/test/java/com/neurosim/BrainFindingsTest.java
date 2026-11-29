package com.neurosim;

import com.neurosim.brain.Brain;
import com.neurosim.brain.ScenarioLibrary;
import com.neurosim.experiment.Experiments;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression tests for qualitative findings from the literature. If parameter tuning breaks one of
 * these, the model no longer reproduces a known property of real brains.
 */
class BrainFindingsTest {
    private static final Map<String, Map<String, Object>> M = new HashMap<>();

    @BeforeAll
    static void runScenarios() {
        for (String id : List.of("baseline_rest", "focused_task", "acute_stress", "chronic_stress", "sleep_deprivation",
                "caffeine_after_sleep_loss", "depression_like", "adhd_like", "adhd_stimulant", "psychedelic_like", "alcohol", "meditation",
                "chronic_stress_rest", "meditation_chronic_stress", "experienced_meditator_chronic_stress")) {
            var s = ScenarioLibrary.ALL.get(id);
            @SuppressWarnings("unchecked")
            Map<String, Object> metrics = (Map<String, Object>) new Brain(s, null, 7).run(60).get("metrics");
            M.put(id, metrics);
        }
    }

    private static double m(String scenario, String metric) { return ((Number) M.get(scenario).get(metric)).doubleValue(); }

    @Test void restingMindWanders() {
        assertTrue(m("baseline_rest", "distinctThoughts") >= 8, "mind-wandering should visit many concepts");
        assertTrue(m("baseline_rest", "meanDwellSec") > 0.7 && m("baseline_rest", "meanDwellSec") < 2.5);
    }

    @Test void taskSuppressesDefaultModeNetwork() {
        assertTrue(m("focused_task", "dmnMinusPfc") < m("baseline_rest", "dmnMinusPfc"));
        assertTrue(m("focused_task", "goalFocus") > 0.85);
    }

    @Test void stressImpairsGoalFocusAndMemory() {
        assertTrue(m("acute_stress", "goalFocus") < m("focused_task", "goalFocus") - 0.3);
        assertTrue(m("chronic_stress", "memoryProbeAccuracy") < m("baseline_rest", "memoryProbeAccuracy") - 0.4);
        assertTrue(m("chronic_stress", "meanWorkingMemoryCapacity") < 2.5);
    }

    @Test void depressionProfileRuminates() {
        assertTrue(m("depression_like", "ruminationIndex") > 3 * m("baseline_rest", "ruminationIndex"));
        assertTrue(m("depression_like", "meanDwellSec") > m("baseline_rest", "meanDwellSec"));
        assertTrue(m("depression_like", "positiveFraction") < m("baseline_rest", "positiveFraction") / 2);
    }

    @Test void sleepLossCausesLapsesAndCaffeinePartlyRescues() {
        assertTrue(m("sleep_deprivation", "blankFraction") > m("focused_task", "blankFraction") + 0.08);
        assertTrue(m("caffeine_after_sleep_loss", "blankFraction") < m("sleep_deprivation", "blankFraction"));
        assertTrue(m("sleep_deprivation", "dominantCorticalFrequencyHz") < m("focused_task", "dominantCorticalFrequencyHz"),
                "EEG should slow with sleep pressure");
    }

    @Test void stimulantRestoresAdhdGoalFocus() {
        assertTrue(m("adhd_stimulant", "goalFocus") > m("adhd_like", "goalFocus"));
        assertTrue(m("adhd_like", "thoughtsPerMinute") > m("adhd_stimulant", "thoughtsPerMinute"));
    }

    @Test void psychedelicsRaiseEntropyAndAlcoholLowersComplexity() {
        assertTrue(m("psychedelic_like", "transitionEntropyBits") > m("baseline_rest", "transitionEntropyBits"));
        assertTrue(m("alcohol", "neuralComplexityLZ") < m("baseline_rest", "neuralComplexityLZ"));
        assertTrue(m("alcohol", "memoryProbeAccuracy") < 0.5, "alcohol impairs hippocampal encoding");
    }

    @Test void meditationReducesRumination() {
        assertTrue(m("meditation", "ruminationIndex") <= m("baseline_rest", "ruminationIndex"));
    }

    @Test void meditationUnderChronicStressHelpsModestly() {
        // vs the matched control (same chemistry and worries, no meditation)
        assertTrue(m("meditation_chronic_stress", "ruminationIndex") < m("chronic_stress_rest", "ruminationIndex"));
        assertTrue(m("meditation_chronic_stress", "dmnMinusPfc") < m("chronic_stress_rest", "dmnMinusPfc") - 0.05);
        // ...but far less effective than in a healthy brain, and one session does not lower cortisol
        assertTrue(m("meditation_chronic_stress", "ruminationIndex") > m("meditation", "ruminationIndex") + 0.3);
        assertTrue(m("meditation_chronic_stress", "mean_cortisol") > 2.0);
    }

    @Test void practiceMakesMeditationWorkUnderStress() {
        String exp = "experienced_meditator_chronic_stress", nov = "meditation_chronic_stress";
        assertTrue(m(exp, "ruminationIndex") < m(nov, "ruminationIndex") - 0.2, "experienced meditator should ruminate much less");
        assertTrue(m(exp, "goalFocus") > m(nov, "goalFocus") + 0.2, "trained attention should hold the breath anchor");
        assertTrue(m(exp, "mindWanderingCaughtPerMin") > 3, "meta-awareness should notice wandering episodes");
        assertTrue(m(exp, "amygdalaActivity") < m(nov, "amygdalaActivity"));
        assertTrue(m(exp, "mean_cortisol") > 1.5, "still under chronic stress: cortisol above healthy baseline");
    }

    /** Mean of a metric over several seeds (for small effects that a single run could flip). */
    @SuppressWarnings("unchecked")
    private static double avg(String scenario, String metric) {
        double s = 0;
        long[] seeds = {7, 11, 23};
        for (long seed : seeds)
            s += ((Number) ((Map<String, Object>) new Brain(ScenarioLibrary.ALL.get(scenario), null, seed).run(60).get("metrics"))
                    .get(metric)).doubleValue();
        return s / seeds.length;
    }

    @Test void meditationWhileSleepDeprivedTradesRuminationForDrowsiness() {
        String med = "meditation_sleep_deprivation", ctrl = "sleep_deprivation_rest";
        assertTrue(avg(med, "ruminationIndex") < avg(ctrl, "ruminationIndex"), "meditation should reduce rumination");
        assertTrue(avg(med, "dmnMinusPfc") < avg(ctrl, "dmnMinusPfc"), "meditation should quieten the DMN");
        assertTrue(avg(med, "blankFraction") > avg(ctrl, "blankFraction"), "quiet practice should invite more lapses when sleepy");
        assertTrue(avg(med, "goalFocus") < avg("meditation", "goalFocus") - 0.1, "sleep loss should weaken the breath anchor");
    }

    @Test @SuppressWarnings("unchecked")
    void stressImpairsFearExtinction() {
        Map<String, Object> r = Experiments.fearConditioning(Map.of("healthy", Map.of(),
                "stressed", Map.of("cortisol", 2.4, "norepinephrine", 1.6)), 10, 20, 7);
        Map<String, Map<String, Object>> c = (Map<String, Map<String, Object>>) r.get("conditions");
        double healthy = (Double) c.get("healthy").get("spontaneousRecovery");
        double stressed = (Double) c.get("stressed").get("spontaneousRecovery");
        assertTrue(stressed > healthy, "stress should increase return of fear");
    }

    @Test @SuppressWarnings("unchecked")
    void dopamineIncreasesRiskSeeking() {
        Map<String, Object> r = Experiments.dopamineBandit(new double[]{0.5, 1.5}, 200, 60, 1);
        Map<String, Map<String, Object>> c = (Map<String, Map<String, Object>>) r.get("conditions");
        assertTrue((Double) c.get("DA=1.50").get("riskyChoiceRate") > (Double) c.get("DA=0.50").get("riskyChoiceRate"));
    }
}
