package com.neurosim.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neurosim.brain.ScenarioLibrary;
import com.neurosim.neuromod.Neuromodulators;
import com.neurosim.rag.HybridRetriever;
import com.neurosim.rag.KnowledgeBase;
import com.neurosim.rag.OllamaEmbedder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * "Ask the neuroscientist": retrieval-augmented explanations of simulation results.
 * Pipeline: question (+ simulation metrics) → hybrid retrieval over the knowledge base →
 * an LLM (local via Ollama by default, or Claude) answers from the passages and metrics, citing [n].
 * If no model is reachable it returns an extractive, offline answer from the same evidence.
 */
@Service
public class NeuroAdvisor {
    private static final Logger log = LoggerFactory.getLogger(NeuroAdvisor.class);

    private static final String SYSTEM = """
            You are a computational neuroscientist explaining results from NeuroSim, a simplified multi-scale \
            brain model (spiking microcircuit, 15-region neural-mass model, and a cognitive layer where thoughts are \
            latching attractors with global-workspace ignition).

            Rules:
            1. Support every claim about real brains with the numbered passages, citing them inline like [2]. \
            Do not invent studies or citations that are not in the passages.
            2. When describing what the simulation did, quote its metrics. Say "in the model" for simulation results \
            and "in humans" or "in studies" for evidence from the passages.
            3. If the passages do not cover something, say so rather than guessing. Mention where the model's \
            simplifications limit the conclusion.
            4. Clinical-like scenarios are research caricatures, not diagnoses. If the user asks about their own \
            health, say briefly that this is not medical advice and suggest a clinician.

            Format: plain text, no markdown headings. Start with a direct answer in one or two sentences, then explain \
            the mechanism, then caveats. Keep it under about 350 words.""";

    private static final String DESIGN_SYSTEM = """
            You design in-silico experiments for NeuroSim. Pick the base scenario that best matches the user's question \
            from the list provided, add neuromodulator overrides only when needed to express the manipulation, choose a \
            sensible control scenario, and predict which metrics should move and in which direction, based on the \
            mechanisms described in the passages. Use only scenario ids, neuromodulator names and metric names that \
            appear in the request. Levels are relative to a healthy baseline of 1.0.

            Fields:
            - hypothesis: one full sentence stating the expected cause and effect.
            - scenarioId: the situation to run. If the question combines a condition with an intervention, pick the \
            intervention's scenario and express the condition through settings.
            - settings: neuromodulator levels that express the manipulation, e.g. chronic stress = cortisol 2.0, \
            serotonin 0.7, norepinephrine 1.3. Empty list if the scenario already expresses everything.
            - durationSec: 60 unless there is a reason to change it (20 to 180).
            - controlScenarioId: what to compare against, usually the same condition without the intervention.
            - predictions: 3 to 5 items, each exactly "<metricName> up" or "<metricName> down".
            - rationale: two to four sentences explaining the mechanism, grounded in the passages.

            Example for "Does caffeine help after a sleepless night?":
            {"hypothesis":"Blocking adenosine with caffeine will partly restore attention after sleep loss.",
             "scenarioId":"caffeine_after_sleep_loss","settings":[],"durationSec":60,"controlScenarioId":"sleep_deprivation",
             "predictions":["blankFraction down","goalFocus up","memoryProbeAccuracy up"],
             "rationale":"Adenosine accumulates with wakefulness and lowers cortical gain and PFC efficacy. Caffeine antagonises \
            adenosine receptors, masking sleep pressure, so lapses fall and focus recovers, but encoding is only partly restored."}""";

    /** JSON schema for {@link ExperimentDesign}, used for constrained decoding by local models. */
    private static final String DESIGN_SCHEMA = """
            {"type":"object","additionalProperties":false,
             "required":["hypothesis","scenarioId","settings","durationSec","controlScenarioId","predictions","rationale"],
             "properties":{
               "hypothesis":{"type":"string"},
               "scenarioId":{"type":"string"},
               "settings":{"type":"array","items":{"type":"object","additionalProperties":false,"required":["name","level"],
                  "properties":{"name":{"type":"string"},"level":{"type":"number"}}}},
               "durationSec":{"type":"number"},
               "controlScenarioId":{"type":"string"},
               "predictions":{"type":"array","items":{"type":"string"}},
               "rationale":{"type":"string"}}}""";

    public record Answer(String answer, List<HybridRetriever.Passage> sources, String mode, String model, String note) {}

    private final HybridRetriever retriever;
    private final LlmProvider provider;       // null when AI is disabled
    private final boolean enabled;
    private final ObjectMapper json = new ObjectMapper();

    public NeuroAdvisor(@Value("${neurosim.ai.enabled:true}") boolean enabled,
                        @Value("${neurosim.ai.provider:ollama}") String providerId,
                        @Value("${neurosim.ai.ollama.url:http://localhost:11434}") String ollamaUrl,
                        @Value("${neurosim.ai.ollama.model:qwen2.5:14b}") String ollamaModel,
                        @Value("${neurosim.ai.ollama.context:8192}") int ollamaContext,
                        @Value("${neurosim.ai.ollama.temperature:0.3}") double ollamaTemperature,
                        @Value("${neurosim.ai.embeddings:ollama}") String embeddings,
                        @Value("${neurosim.ai.ollama.embed-model:nomic-embed-text}") String embedModel,
                        @Value("${neurosim.ai.claude.model:claude-opus-5-5}") String claudeModel) throws IOException {
        this.enabled = enabled;
        this.provider = !enabled ? null : switch (providerId.toLowerCase(Locale.ROOT)) {
            case "claude" -> new ClaudeProvider(claudeModel);
            case "ollama" -> new OllamaProvider(ollamaUrl, ollamaModel, ollamaContext, ollamaTemperature);
            default -> throw new IllegalArgumentException("neurosim.ai.provider must be 'ollama' or 'claude'");
        };
        Map<String, String> docs = new LinkedHashMap<>();
        for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath:knowledge/*.md"))
            docs.put(r.getFilename().replace(".md", ""), new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        boolean neural = enabled && embeddings.equalsIgnoreCase("ollama");
        this.retriever = new HybridRetriever(KnowledgeBase.fromDocuments(docs), neural ? new OllamaEmbedder(ollamaUrl, embedModel) : null);
        log.info("Knowledge base: {} documents, {} chunks; neural embeddings {}", docs.size(), retriever.size(), retriever.neuralStatus());
        if (provider != null) log.info("LLM provider: {} / {} ({})", provider.id(), provider.model(),
                provider.unavailableReason() == null ? "ready" : provider.unavailableReason());
    }

    public List<HybridRetriever.Passage> search(String q, int k) { return retriever.retrieve(q, k); }

    public Map<String, Object> status() {
        Map<String, Object> s = new LinkedHashMap<>();
        String reason = reason();
        s.put("enabled", enabled);
        s.put("provider", provider == null ? null : provider.id());
        s.put("model", provider == null ? null : provider.model());
        s.put("clientReady", reason == null);
        s.put("unavailableReason", reason);
        s.put("retrieval", retriever.channels());
        s.put("neuralEmbeddings", retriever.neuralStatus());
        s.put("knowledgeChunks", retriever.size());
        return s;
    }

    private String reason() {
        if (provider == null) return "disabled by neurosim.ai.enabled=false";
        return provider.unavailableReason();
    }

    public Answer ask(String question, Map<String, Object> simulation) {
        String retrievalQuery = question;
        if (simulation != null && simulation.get("scenarioName") != null) retrievalQuery += " " + simulation.get("scenarioName");
        List<HybridRetriever.Passage> passages = retriever.retrieve(retrievalQuery, 6);
        List<String> obs = simulation == null ? List.of() : MetricInterpreter.observations(castMap(simulation.get("metrics")));

        String reason = reason();
        if (reason != null) return offline(question, passages, obs, "Offline mode: " + reason + ".");
        try {
            String text = provider.chat(SYSTEM, userPrompt(question, simulation, obs, passages));
            return new Answer(text, passages, provider.id(), provider.model(), null);
        } catch (LlmProvider.Unavailable e) {
            log.warn("{} call failed: {}", provider.id(), e.getMessage());
            return offline(question, passages, obs, e.getMessage() + ". Showing retrieved evidence instead.");
        }
    }

    private String userPrompt(String question, Map<String, Object> simulation, List<String> obs, List<HybridRetriever.Passage> passages) {
        StringBuilder sb = new StringBuilder("<passages>\n");
        for (HybridRetriever.Passage p : passages)
            sb.append("[").append(p.rank()).append("] ").append(p.docTitle()).append(" — ").append(p.section()).append("\n")
              .append(p.text()).append("\n\n");
        sb.append("</passages>\n\n");
        if (simulation != null) {
            sb.append("<simulation>\n");
            try { sb.append(json.writerWithDefaultPrettyPrinter().writeValueAsString(simulation)); }
            catch (Exception e) { sb.append(simulation); }
            sb.append("\nAutomatic observations (vs. healthy baseline):\n");
            for (String o : obs) sb.append("- ").append(o).append("\n");
            sb.append("</simulation>\n\n");
        }
        sb.append("<question>\n").append(question).append("\n</question>");
        return sb.toString();
    }

    private Answer offline(String question, List<HybridRetriever.Passage> passages, List<String> obs, String note) {
        StringBuilder sb = new StringBuilder();
        if (!obs.isEmpty()) {
            sb.append("What the model shows:\n");
            for (String o : obs) sb.append("• ").append(o).append("\n");
            sb.append("\n");
        }
        sb.append("Most relevant evidence for \"").append(question).append("\":\n");
        for (HybridRetriever.Passage p : passages.subList(0, Math.min(3, passages.size())))
            sb.append("[").append(p.rank()).append("] ").append(p.docTitle()).append(" — ").append(p.section()).append(": ")
              .append(firstSentences(p.text(), 2)).append("\n");
        return new Answer(sb.toString().trim(), passages, "offline", null, note);
    }

    /** First-person narration of a run's thought sequence (model when available, template otherwise). */
    public Answer narrate(Narrator.Request r) {
        String reason = reason();
        if (reason == null) {
            try {
                String text = provider.chat(Narrator.SYSTEM, Narrator.userPrompt(r));
                return new Answer(text, List.of(), provider.id(), provider.model(), null);
            } catch (LlmProvider.Unavailable e) {
                log.warn("{} narration failed: {}", provider.id(), e.getMessage());
                return new Answer(Narrator.template(r), List.of(), "template", null, e.getMessage() + "; used the template narrator.");
            }
        }
        return new Answer(Narrator.template(r), List.of(), "template", null, "No language model available (" + reason + "); used the template narrator.");
    }

    public record InterpretedEvents(List<com.neurosim.persona.LifeEvent> events) {}

    private static final String EVENT_SYSTEM = """
            You classify short descriptions of something added to a fictional person's day or life into structured events
            for a brain simulator. Use only these kinds: exercise, walk, meal, skip_meal, caffeine, skip_caffeine, call, visit,
            news, nap, life, cancel, change. Use "cancel" when a listed part of the day no longer happens, and "change" when a
            listed part still happens but differently (time, who is there, place, food, weather, activity, or how it goes:
            outcome -1..1); for both, target must be copied exactly from the listed day parts, and change lists only what the
            text says changes (other fields null). For any other kind, target and change are null. Use "news" for any emotionally charged moment (an argument, praise, a scare, a surprise) with
            valence -1..1 and intensity 0..1. Use "life" only for lasting life changes with no time of day (a new job, a breakup).
            hour is 0-24 (decimal) or null when no time is given; after is null unless the text names a part of the day, and then
            it must be copied exactly from the listed day parts. person must be a listed person id, or a short new name such as
            "an old friend", or null. Keep label under 40 characters. Never invent details that are not in the text.""";

    private static final String EVENT_SCHEMA = """
            {"type":"object","additionalProperties":false,"required":["events"],
             "properties":{"events":{"type":"array","items":{"type":"object","additionalProperties":false,
               "required":["text","kind","hour","after","durationMin","intensity","valence","person","food","scope","label","target","change"],
               "properties":{
                 "text":{"type":"string"},"kind":{"type":"string"},
                 "hour":{"type":["number","null"]},"after":{"type":["string","null"]},
                 "durationMin":{"type":["number","null"]},"intensity":{"type":["number","null"]},
                 "valence":{"type":["number","null"]},"person":{"type":["string","null"]},
                 "food":{"type":["string","null"]},"scope":{"type":"string"},"label":{"type":"string"},
                 "target":{"type":["string","null"]},
                 "change":{"type":["object","null"],"additionalProperties":false,
                   "required":["hour","addPeople","removePeople","alone","location","food","weather","activity","outcome"],
                   "properties":{"hour":{"type":["number","null"]},
                     "addPeople":{"type":["array","null"],"items":{"type":"string"}},
                     "removePeople":{"type":["array","null"],"items":{"type":"string"}},
                     "alone":{"type":["boolean","null"]},"location":{"type":["string","null"]},"food":{"type":["string","null"]},
                     "weather":{"type":["string","null"]},"activity":{"type":["string","null"]},"outcome":{"type":["number","null"]}}}}}}}}""";

    /** Ask the model to classify event text the rule-based parser could not. Returns null when no model is available. */
    public List<com.neurosim.persona.LifeEvent> interpretEvents(String text, String context) {
        if (reason() != null) return null;
        try {
            InterpretedEvents r = provider.structured(EVENT_SYSTEM, context + "\n<text>" + text + "</text>", InterpretedEvents.class, EVENT_SCHEMA);
            return r == null || r.events() == null ? null : r.events();
        } catch (LlmProvider.Unavailable e) {
            log.warn("{} event interpretation failed: {}", provider.id(), e.getMessage());
            return null;
        }
    }

    /** Turn a free-text research question into a runnable, validated experiment. */
    public Map<String, Object> design(String question) {
        List<HybridRetriever.Passage> passages = retriever.retrieve(question, 5);
        ExperimentDesign d = null;
        String mode = "offline", note = null;
        String reason = reason();
        if (reason == null) {
            try {
                StringBuilder sb = new StringBuilder("<scenarios>\n");
                ScenarioLibrary.ALL.values().forEach(s -> sb.append(s.id()).append(": ").append(s.description()).append("\n"));
                sb.append("</scenarios>\n<neuromodulators>").append(String.join(", ", Neuromodulators.NAMES)).append("</neuromodulators>\n");
                sb.append("<metrics>thoughtsPerMinute, meanDwellSec, transitionEntropyBits, ruminationIndex, positiveFraction, blankFraction, ")
                  .append("goalFocus, meanWorkingMemoryCapacity, memoryProbeAccuracy, mean_cortisol, mean_norepinephrine, dmnMinusPfc, ")
                  .append("amygdalaActivity, neuralComplexityLZ, dominantCorticalFrequencyHz</metrics>\n<passages>\n");
                passages.forEach(p -> sb.append("[").append(p.rank()).append("] ").append(p.text()).append("\n\n"));
                sb.append("</passages>\n<question>").append(question).append("</question>");
                d = provider.structured(DESIGN_SYSTEM, sb.toString(), ExperimentDesign.class, DESIGN_SCHEMA);
                mode = provider.id();
            } catch (LlmProvider.Unavailable e) {
                log.warn("{} design call failed: {}", provider.id(), e.getMessage());
                note = e.getMessage() + "; using keyword-based design.";
            }
        } else note = "Offline mode: " + reason;
        if (d == null) d = heuristicDesign(question);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("design", validate(d));
        out.put("mode", mode);
        out.put("model", provider == null ? null : provider.model());
        out.put("note", note);
        out.put("sources", passages);
        return out;
    }

    /** Never trust model output blindly: clamp and filter to things the simulator can actually run. */
    static ExperimentDesign validate(ExperimentDesign d) {
        String sid = ScenarioLibrary.ALL.containsKey(d.scenarioId()) ? d.scenarioId() : "baseline_rest";
        String ctrl = ScenarioLibrary.ALL.containsKey(d.controlScenarioId()) ? d.controlScenarioId() : "baseline_rest";
        List<ExperimentDesign.Setting> ok = new ArrayList<>();
        if (d.settings() != null)
            for (ExperimentDesign.Setting s : d.settings())
                if (s != null && List.of(Neuromodulators.NAMES).contains(s.name()))
                    ok.add(new ExperimentDesign.Setting(s.name(), Math.max(0, Math.min(s.name().equals("adenosine") ? 1 : 3, s.level()))));
        double dur = Math.max(20, Math.min(180, d.durationSec() <= 0 ? 60 : d.durationSec()));
        return new ExperimentDesign(d.hypothesis(), sid, ok, dur, ctrl, d.predictions() == null ? List.of() : d.predictions(), d.rationale());
    }

    static ExperimentDesign heuristicDesign(String q) {
        String s = q.toLowerCase(Locale.ROOT);
        String[][] rules = {{"psychedel", "psychedelic_like"}, {"lsd", "psychedelic_like"}, {"alcohol", "alcohol"},
                {"drunk", "alcohol"}, {"caffeine", "caffeine_after_sleep_loss"}, {"sleep dep", "sleep_deprivation"},
                {"tired", "sleep_deprivation"}, {"dream", "sleep_night"}, {"sleep", "sleep_night"}, {"chronic", "chronic_stress"},
                {"stress", "acute_stress"}, {"depress", "depression_like"}, {"anx", "anxiety_like"}, {"adhd", "adhd_like"},
                {"stimulant", "adhd_stimulant"}, {"meditat", "meditation"}, {"flow", "flow_state"}, {"focus", "focused_task"}};
        if (s.contains("meditat") && (s.contains("experienc") || s.contains("practice") || s.contains("years") || s.contains("expert")))
            return new ExperimentDesign("Years of practice will make meditation markedly more effective against stress-driven rumination "
                    + "than a novice's first sessions.", "experienced_meditator_chronic_stress", List.of(), 60, "meditation_chronic_stress",
                    List.of("ruminationIndex down", "goalFocus up", "mindWanderingCaughtPerMin up", "amygdalaActivity down"),
                    "Training strengthens PFC/ACC attention control and meta-awareness and dampens amygdala reactivity; the "
                    + "novice under identical stress is the control.");
        if (s.contains("meditat") && s.contains("stress"))
            return new ExperimentDesign("Meditating will reduce rumination and default-mode activity in a chronically stressed brain, "
                    + "relative to sitting idle with the same worries.", "meditation_chronic_stress", List.of(), 60, "chronic_stress_rest",
                    List.of("ruminationIndex down", "dmnMinusPfc down", "mean_cortisol up"),
                    "Matched control: same chemistry and intrusive worries, without the attentional anchor.");
        String sid = "baseline_rest";
        for (String[] r : rules) if (s.contains(r[0])) { sid = r[1]; break; }
        String ctrl = ScenarioLibrary.ALL.get(sid).events().stream().anyMatch(e -> e.type().name().equals("TASK")) ? "focused_task" : "baseline_rest";
        if (sid.equals(ctrl)) ctrl = "baseline_rest";
        return new ExperimentDesign("Compare " + sid + " against " + ctrl + " to test the question.", sid, List.of(), 60, ctrl,
                ScenarioLibrary.ALL.get(sid).expectations(), "Keyword-matched scenario; its expectations come from the literature notes.");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object o) { return o instanceof Map<?, ?> m ? (Map<String, Object>) m : null; }

    private static String firstSentences(String t, int n) {
        String[] parts = t.replace("\n", " ").split("(?<=[.!?])\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(n, parts.length); i++) sb.append(parts[i]).append(' ');
        return sb.toString().trim();
    }
}
