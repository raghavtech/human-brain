package com.neurosim.ai;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/** Structured output schema for the AI experiment designer (derived into JSON schema by the SDK). */
public record ExperimentDesign(
        @JsonPropertyDescription("One-sentence testable hypothesis")
        String hypothesis,
        @JsonPropertyDescription("Id of the base scenario to run, chosen from the provided list")
        String scenarioId,
        @JsonPropertyDescription("Neuromodulator set-point overrides; empty if the scenario already fits")
        List<Setting> settings,
        @JsonPropertyDescription("Simulated duration in seconds, 20 to 180")
        double durationSec,
        @JsonPropertyDescription("Id of a control scenario to compare against")
        String controlScenarioId,
        @JsonPropertyDescription("Metric names expected to change, each with direction, e.g. 'ruminationIndex up'")
        List<String> predictions,
        @JsonPropertyDescription("Two to four sentences of mechanistic rationale")
        String rationale) {

    public record Setting(
            @JsonPropertyDescription("Neuromodulator name, one of the provided names")
            String name,
            @JsonPropertyDescription("Level relative to healthy baseline 1.0 (adenosine 0-1, ht2aAgonism 0-2)")
            double level) {}
}
