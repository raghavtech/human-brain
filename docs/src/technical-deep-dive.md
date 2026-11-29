---
title: NeuroSim — Technical Deep Dive
audience: Technical architects and developers
summary: Architecture, models and equations, data flow, AI/RAG design, API, quality strategy, extension points, runbook and a 35-minute technical demo script.
updated: 2026-11-29
---

## System overview

NeuroSim is a two-tier app. A stateless Java 17 / Spring Boot 3.3 service holds the simulation engine and the AI layer; an Angular 22 single-page app renders results. Local Ollama models serve generation and embeddings. There is no database: every simulation is computed on request from a scenario, a seed and optional overrides, so results are reproducible by construction.

| Layer | Technology | Responsibility | Location |
| --- | --- | --- | --- |
| UI | Angular 22, standalone components, signals (zoneless), hand-built SVG/canvas charts | Five pages; no chart libraries | `frontend/src/app` |
| API | Spring Web MVC, Jackson | REST endpoints, input validation, CORS for `:4200` | `api/` |
| Simulation engine | Plain Java, no dependencies | Three model levels + neuromodulators, scenarios, experiments | `math/` `neuromod/` `neuron/` `synapse/` `circuit/` `mass/` `cognition/` `brain/` `experiment/` |
| AI / RAG | java.net.http + Jackson; Anthropic Java SDK 3.3.0 (optional) | Hybrid retrieval, LLM providers, metric interpretation | `rag/` `ai/` |
| Models | Ollama: `qwen2.5:14b`, `nomic-embed-text` | Generation (incl. JSON-schema constrained), 768-dim embeddings | external process, `:11434` |

Scale: about 5,700 lines across 43 Java main, 3 Java test and 15 TypeScript source files, plus 12 knowledge-base documents. Ports: backend `8090`, frontend dev server `4200` (proxies `/api`). The diagram below shows how the parts call each other.

<!-- diagram:architecture -->

The neuromodulator layer (highlighted) is the only coupling between levels: each level reads `Effects`, and threat, reward and novelty from cognition flow back into the chemistry. The AI side never calls the engine; it receives a run's metrics from the UI.

## The simulation model

Three levels of brain model run at their own time steps and are coupled through one shared neuromodulator layer. Every chemistry-to-function assumption lives in one file, `neuromod/Effects.java`, so it can be reviewed in one place.

| Level | Model | Time step | Key classes | Outputs |
| --- | --- | --- | --- | --- |
| Neuromodulators | First-order kinetics to set points + event-driven release; Borbély sleep pressure | 10 ms | `NeuromodulatorSystem`, `Effects` | 9 chemical levels → 14 functional effects |
| 1 · Spiking microcircuit | Izhikevich neurons (80% RS, 20% FS), exponential synapses, STDP, DA three-factor learning | 1 ms | `IzhikevichPopulation`, `Projection`, `CorticalColumn` | Rasters, rates, LFP spectrum, synchrony |
| 2 · Whole-brain neural mass | 15 Wilson–Cowan E/I nodes, connectome with conduction delays, Balloon–Windkessel BOLD | 0.5 ms | `WholeBrainModel`, `Connectome`, `BalloonBold` | Region activity, band power, functional connectivity, BOLD |
| 3 · Cognition | Latching attractors + ignition; working memory; hippocampus; amygdala; basal ganglia; DDM; predictive coding | 10 ms | `ThoughtStream`, `WorkingMemory`, `Hippocampus`, `Amygdala`, `BasalGanglia`, `DriftDiffusion`, `PredictiveCoder` | Thought events with sources, WM, memory, metrics |

**Thought formation** is the core idea. Each concept k is an assembly with activity m and adaptation θ. Max-based lateral inhibition lets one win; adaptation makes it tire after about a second, and the next most associated or biased concept takes over (latching dynamics):

```latex
\tau_m \dot m_k = -m_k + \sigma\Big(\beta\big[g\,(w_s m_k + w_a \textstyle\sum_j A'_{kj} m_j) - w_i \max_{j\neq k} m_j - \theta_k + b + I_k - x_0\big]\Big) + \xi
```

```latex
\tau_a \dot\theta_k = -\theta_k + \alpha \cdot \text{adapt}\cdot m_k
```

A concept above 0.7 *ignites* and becomes conscious content (global workspace); hysteresis holds it until it falls below 0.45. The bias I_k sums senses (× sensory precision), PFC goals (× efficacy^1.5 × attention training), working memory, hippocampal recall, negativity bias, learned fear, default-mode self-relevance and dopamine reward-seeking.

**Whole-brain node** (per region, with delays d_ij and region-specific gain g):

```latex
\tau_E \dot E_i = -E_i + (1-E_i)\,S_E\big(c_1E_i - c_2 I_i\,\gamma + g_i\,(G\textstyle\sum_j C_{ij}E_j(t-d_{ij}) + P + u_i) + \xi\big)
```

The baseline drive sits just inside the Wilson–Cowan limit cycle, so rest oscillates in the alpha range (12.7 Hz), engagement shifts to beta (14.7 Hz) and sleep pressure or sedation slow it to theta (6.8 Hz).

**Chemistry to function** uses Gaussian inverted-U curves, U(x) = exp(−(x − x\*)² / 2w²): PFC efficacy = U(DA) · U(NE) · U(cortisol), reduced by adenosine and GABA excess; hippocampal efficacy = U(cortisol) · sleep and GABA penalties; low serotonin lowers adaptation (sticky thoughts) and raises negativity bias.

## Runtime data flow: one 10 ms tick

`Brain.run(durationSec)` loops over cognitive ticks. Each tick runs six steps, and the last step feeds the first step of the next tick, closing the thought ↔ chemistry loop.

1. **Environment snapshot.** `Environment.at(t)` returns active cues, threat level, task demand and goals, reward concepts and the awake/asleep flag.
2. **Bias assembly.** A bias I_k is computed for each of 34 concepts from senses, goals, working memory, recall, emotion, default-mode drive and dopamine. Traits apply here: `attentionTraining` scales the goal bias, and a return impulse decays from the last meta-awareness noticing. During sleep, hippocampal replay injects stored episodes.
3. **Thought step.** `ThoughtStream.step()` integrates m and θ and returns the conscious concept or −1.
4. **Ignition events** (only when content changes):
    1. working-memory gating (`WorkingMemory.offer`)
    2. hippocampal encoding of the (previous, current) pair and cued recall that biases associates
    3. amygdala appraisal → thought-driven threat
    4. reward check → reward-prediction error (RPE)
    5. meta-awareness monitor: when off-task longer than 4 / metaAwareness seconds, it releases the current thought and pulses the goal
5. **Chemistry.** `NeuromodulatorSystem.step(dt, rpe, threat, novelty, awake)` updates the 9 levels and recomputes `Effects`.
6. **Neural mass.** Region drives are derived from cognition (cues → thalamus and sensory cortex, task → PFC and ACC, threat → amygdala and hypothalamus, RPE → striatum and OFC). `WholeBrainModel.step` runs 20 × 0.5 ms substeps; `BalloonBold` integrates BOLD.

After the loop, `assemble()` downsamples every series to 600 points, computes spectra on up to 60 s of 1 kHz region data (Welch), functional connectivity, Kuramoto synchrony, Lempel–Ziv complexity and about 25 metrics.

**Performance** (laptop, single thread, seed 7, 60 s simulated): 6,000 cognitive ticks and 120,000 neural-mass steps complete in **270–700 ms**, depending on the scenario. The `/api/simulate` response is about 0.9 MB of JSON before gzip (compression is on). Duration is capped at 300 s; compare runs at most 16 scenarios of up to 120 s.

## AI and RAG subsystem

The advisor answers questions about runs and designs experiments, grounded in a curated knowledge base. It degrades gracefully: no LLM means an evidence-only answer; no embedding model means two-channel retrieval. Entry point: `ai/NeuroAdvisor.java`.

**Retrieval pipeline** (`rag/HybridRetriever`, over 12 markdown docs split into 57 section chunks with paragraph overlap):

1. Query expansion with domain synonyms, so lay terms reach mechanism vocabulary ("stress" → cortisol, HPA, norepinephrine).
2. Three rankings:
    1. BM25 (k1 = 1.4, b = 0.75)
    2. 2048-dim signed-hashing TF-IDF over unigrams, bigrams and character 4-grams
    3. `nomic-embed-text` 768-dim embeddings via Ollama, with `search_document:` / `search_query:` prefixes
3. Reciprocal-rank fusion (k = 60; neural channel weighted 1.5×).
4. Maximal-marginal-relevance re-ranking (λ = 0.75), capped at 2 passages per document for source diversity.

**Generation** sits behind `LlmProvider` (`id`, `model`, `unavailableReason`, `chat`, `structured`):

| Provider | Transport | Structured output | Selected by |
| --- | --- | --- | --- |
| `OllamaProvider` (default) | `POST /api/chat`, non-streaming, `num_ctx` 8192, temperature 0.3, `keep_alive` 15 m | JSON schema in Ollama's `format` field (constrained decoding); field rules + a worked example in the prompt, because the model never sees schema descriptions | `neurosim.ai.provider=ollama` |
| `ClaudeProvider` | Anthropic Java SDK, `claude-opus-5-5`, effort medium, server-side refusal fallback (beta) | SDK typed `outputConfig(ExperimentDesign.class)` | `neurosim.ai.provider=claude` + `ANTHROPIC_API_KEY` or `ant auth login` |

**Grounding contract.** The system prompt requires inline [n] citations to retrieved passages only, "in the model" vs "in humans" wording, an admission when passages don't cover something, and a not-medical-advice line for personal health questions. `MetricInterpreter` adds plain-language observations of the run, measured against reference ranges (for example healthy resting rumination 8–41%, median 33%, across 12 seeds).

**Never trust model output blindly.** `NeuroAdvisor.validate()` replaces unknown scenario ids with `baseline_rest`, drops unknown neuromodulators, clamps levels to [0, 3] (adenosine [0, 1]) and duration to [20, 180] s before anything runs.

**Availability and failure.** `OllamaProvider` checks `/api/tags` for the model (cached 15 s). `ClaudeProvider` detects credentials explicitly, because the SDK builds a client even without them, and latches 401/403 so it stops retrying. Any `LlmProvider.Unavailable` falls back to an extractive answer (observations + the top 3 passages) with a note explaining why. Measured on the local 14B model: answers in 15–40 s; experiment designs in about 16 s.

## REST API reference

All endpoints are JSON under `/api` on port 8090. Invalid input returns 400 with a message; nothing is persisted.

| Method | Path | Body / params | Returns | Limits |
| --- | --- | --- | --- | --- |
| GET | `/api/scenarios` | — | 20 scenarios: setpoints, events, expectations, traits | — |
| GET | `/api/connectome` | — | 15 regions, weight matrix, delays (ms) | — |
| GET | `/api/concepts` | — | 34 concepts, association matrix | — |
| GET | `/api/neuromodulators` | — | Baseline levels and effects | — |
| POST | `/api/effects` | `{dopamine: 0.6, …}` | 14 functional effects (live slider preview) | Known names only |
| POST | `/api/simulate` | `{scenarioId, durationSec, seed, overrides}` | Full run: time series, thoughts, regions, BOLD, bands, FC, metrics | 5–300 s |
| POST | `/api/compare` | `{scenarioIds[], durationSec, seed}` | Metrics + expectations per scenario | 1–16 ids, 10–120 s |
| POST | `/api/experiments/fear` | `{profiles?, acquisitionTrials?, extinctionTrials?, delayDays?}` | Trial curves, spontaneous recovery | ≤ 50 / 100 trials |
| POST | `/api/experiments/bandit` | `{dopamineLevels[], trials, runs}` | Learning curves, risky-choice rate | ≤ 6 levels, ≤ 500 runs |
| POST | `/api/experiments/perception` | `{sensoryPrecisions[], priorPrecisions[]}` | Prior dominance grid, free-energy traces | ≤ 49 cells |
| POST | `/api/experiments/column` | `{neuromodulators, durationMs, nExc, nInh, thalamicDrive, stdp}` | Raster (≤ 15k spikes), rates, LFP, bands | ≤ 5 s, ≤ 1,600 E |
| POST | `/api/experiments/decision` | `{profiles?, trials}` | Simulated vs analytic accuracy and RT | ≤ 5,000 trials |
| GET | `/api/ai/status` | — | Provider, model, readiness, retrieval channels | — |
| GET | `/api/ai/search` | `q`, `k` | Ranked passages | k ≤ 10 |
| POST | `/api/ai/ask` | `{question, simulation?: {scenarioName, metrics}}` | `{answer, sources[], mode, model, note}` | ≤ 4,000 chars |
| POST | `/api/ai/design` | `{question}` | Validated `ExperimentDesign` + sources | ≤ 2,000 chars |

A reproducible run, the same call the UI makes:

```bash
curl -s -X POST localhost:8090/api/simulate -H 'Content-Type: application/json' \
  -d '{"scenarioId":"depression_like","durationSec":60,"seed":7,"overrides":{"serotonin":1.0}}' \
  | jq '.metrics | {ruminationIndex, meanDwellSec}'
# → {"ruminationIndex": 0.59, "meanDwellSec": 1.36}
```

## Quality strategy

A simulator can be wrong in two ways: its math can be wrong, or its math can be right but the brain it describes unrealistic. Each layer of tests guards against one of these. All 31 run in about 25 s with `mvn test`, need no network, and never call an LLM.

| Suite | Tests | What it guards | Examples |
| --- | --- | --- | --- |
| `MathAndModelTest` | 10 | Numerics against closed-form answers | FFT round trip; LIF rate vs its f–I formula; drift-diffusion accuracy and RT vs analytic; predictive coding converges to the exact Bayesian posterior; CA3 pattern completion; dentate decorrelation; PFC inverted-U |
| `BrainFindingsTest` | 13 | Published qualitative findings as regression tests | Task suppresses DMN; stress cuts goal focus by > 0.3; depression ruminates 3× baseline; sleep loss causes lapses and EEG slowing; caffeine partly rescues; stimulant restores ADHD focus; dopamine raises risk-seeking; stress increases fear relapse; meditation findings |
| `RagAndApiTest` | 8 | Retrieval relevance, API contracts, offline AI | Top document for 5 queries; source diversity; 400 on bad input; offline answer has 6 sources; designer fallback is valid |

**Practices worth copying**

- **Matched controls.** Comparing meditation-under-stress with `chronic_stress` was confounded, because that scenario's math task acts as a distraction. Every intervention scenario now has a control that differs only in the intervention (`chronic_stress_rest`, `sleep_deprivation_rest`).
- **Multi-seed assertions for small effects.** Effects under about 10 points are asserted on a 3-seed average (`avg()` helper), so one lucky seed can't pass or fail them.
- **Direction, not magnitude.** Assertions compare scenarios ("lower than"); they don't pin exact values, because parameters are illustrative.
- **Inspect before trusting.** Two real bugs were caught by reading thought streams rather than aggregate metrics: meta-awareness was timing single thoughts instead of whole wandering episodes, and a reference range came from a single seed.

## Extending NeuroSim

Most extensions are data, not code: one entry in a table or library. Add a `BrainFindingsTest` assertion for any new behaviour you claim.

| To add | Edit | What to write | Frontend change |
| --- | --- | --- | --- |
| A scenario | `brain/ScenarioLibrary.java` | `add(new Scenario(id, name, category, description, setpoints, threatSensitivity, durationSec, events, expectations[, traits]))`; add a matched control for any intervention | None (loaded from `/api/scenarios`) |
| A trained trait | `Scenario` javadoc + `Brain.run` | Read with `scenario.trait("name", default)`; default must leave existing scenarios unchanged | Optional label in `simulate.ts` `traitList` |
| A concept | `cognition/ConceptWorld.java` | A row in `DEFAULT` (name, category, valence, self-relevance) + edges in `LINKS` | None |
| A neuromodulator effect | `neuromod/Effects.java` | A new record component computed in `Effects.of()`; consume it where it acts | Optional row in `fxRows` |
| A brain region | `mass/Connectome.java` | A `Region` (id, name, function, inhibitory?, x, y) + `EDGES`; drive it in `Brain` step 6 | None (brain map reads the connectome) |
| A metric | `Brain.assemble()` | `m.put("key", value)` | An entry in `METRICS` (`core/state.ts`) |
| An experiment | `experiment/Experiments.java` + `ExperimentController` | A static method returning a `Map` + a POST endpoint with bounds | A tab in `pages/experiments.ts` |
| An LLM provider | `ai/` | Implement `LlmProvider`; add a case in the `NeuroAdvisor` constructor switch | None |
| An embedder | `rag/` | Implement `TextEmbedder` (`embedDocuments`, `embedQuery`, L2-normalised) | None |
| Knowledge | `resources/knowledge/*.md` | Markdown with `## Section` headings and primary references | None (re-indexed at start-up) |

Example: the matched control for the meditation study is one entry plus a shared event helper.

```java
add(new Scenario("chronic_stress_rest", "Chronic stress, sitting quietly (no meditation)", "stress",
        "The same chronically stressed brain and worries, with no attentional anchor.",
        Map.of("cortisol", 2.0, "serotonin", 0.75, "norepinephrine", 1.3), 1.5, 60,
        stressIntrusions(false),               // same worries; true = meditate on the breath
        List.of("Default-mode-driven worry: high rumination")));
```

## Design decisions, trade-offs and roadmap

| Decision | Why | Cost accepted |
| --- | --- | --- |
| Multi-scale coupling instead of one giant spiking model | Thoughts, rhythms and chemistry visible together on a laptop in under a second | Levels are coupled by hand-designed drives, not derived from one another |
| Thought = latching attractors with ignition | An established theory (Treves; Dehaene) that yields interpretable, sourced thought events | 34 hand-built concepts; no language or learned semantics |
| Stateless, compute-on-request, seeded | Reproducible, no database, trivially scalable | Re-running costs CPU; no saved experiment history |
| Zero-dependency engine (own FFT, linear algebra, info theory) | Small, auditable, portable to any JVM | No BLAS speed-ups; the spiking column stays small |
| Hand-built SVG/canvas charts, no chart library | 71 kB gzipped bundle; full control of interaction | More code to maintain per chart |
| Local LLM by default, Claude optional | Privacy and zero running cost | 14B answers are less precise; occasional misplaced citation |
| Hashed TF-IDF kept alongside neural embeddings | Retrieval still works when Ollama is down | A third ranking to fuse and tune |

**Known limitations.** Connectome weights are qualitative. Parameters are hand-tuned to reproduce the *direction* of findings. The `/api/simulate` payload is about 0.9 MB. Simulation is single-threaded and synchronous per request, so long compares block a request thread. There is no authentication.

**Roadmap**, in order of value:

1. Real connectome: HCP diffusion-MRI parcellation; fit global coupling to resting-state fMRI.
2. Regional gains from PET receptor-density atlases instead of per-region cases.
3. Learned semantics: concepts and associations from embeddings or word-association norms.
4. Parameter inference (simulation-based inference) against behavioural datasets.
5. Engineering: async jobs and streaming results for long runs, slimmer payloads (binary or on-demand series), saved experiments, auth, Docker Compose.
6. GPU spiking columns per region, with the neural mass as the mean field.

## Runbook

Requirements: Java 17+, Maven 3.9, Node 20+, Ollama. Source: [github.com/raghavtech/human-brain](https://github.com/raghavtech/human-brain) (private).

```bash
# models (once)
ollama pull qwen2.5:14b && ollama pull nomic-embed-text

# backend: build, test, run on :8090
cd backend
mvn package                     # compiles + runs all 31 tests
java -jar target/neurosim-backend-0.1.0.jar

# frontend: dev server on :4200 (proxies /api to :8090)
cd frontend && npm install && npm start
```

**Configuration** (`backend/src/main/resources/application.properties`, or `--key=value` on the command line):

| Property | Default | Notes |
| --- | --- | --- |
| `server.port` | `8090` | Change `frontend/proxy.conf.json` to match |
| `neurosim.ai.enabled` | `true` | `false` = evidence-only answers, no model calls |
| `neurosim.ai.provider` | `ollama` | or `claude` |
| `neurosim.ai.ollama.model` | `qwen2.5:14b` | Any pulled chat model |
| `neurosim.ai.ollama.context` | `8192` | `num_ctx` |
| `neurosim.ai.embeddings` | `ollama` | or `hashed` (no embedding model) |
| `neurosim.ai.claude.model` | `claude-opus-5-5` | Used only when provider = claude |

**Troubleshooting**

| Symptom | Cause | Fix |
| --- | --- | --- |
| "Port 8080 was already in use" | An old config or another service | The backend uses 8090; check `server.port` |
| AI badge says offline | Ollama not running, or the model isn't pulled | Start Ollama; `ollama list`; the reason shows at `GET /api/ai/status` |
| Log says "neural embeddings unavailable" | Ollama was down at start-up | Start Ollama, then restart the backend (chunks are embedded once at start-up) |
| First AI answer takes over 40 s | Model loading into memory | Pre-warm with one question; `keep_alive` holds it for 15 min |
| Claude answers come back offline | No credentials, or credentials rejected (latched) | Set `ANTHROPIC_API_KEY` or `ant auth login`, then restart |
| UI shows "Simulation failed" | Backend down, or the proxy port is wrong | Check `curl localhost:8090/api/scenarios` |

## Technical demo script (35 minutes)

The story: one run end to end, then down through the layers that produced it, then how we know it's right and how to extend it. Before starting:

- three windows ready: the app (:4200), a terminal in the repo root, and the IDE
- the backend running and the AI pre-warmed with one question
- seed 7 everywhere

### 1 · The product in one run (0:00–3:00)

**Show:** UI → *Acute stress* → Run.

**Say:** "One request, 60 simulated seconds, about 400 ms. Everything on this page — thoughts, chemistry, 15 brain regions, simulated fMRI, spectra — came from one stateless POST with a scenario id and a seed." Then show it in the terminal:

```bash
curl -s -o /dev/null -w '%{time_total}s\n' -X POST localhost:8090/api/simulate \
  -H 'Content-Type: application/json' -d '{"scenarioId":"acute_stress","seed":7}'
```

### 2 · Architecture (3:00–8:00)

**Show:** the diagram in this doc, then the Blueprint tab, then the package tree in the IDE.

**Say:**

- The engine is plain Java with no dependencies: own FFT, linear algebra and information theory.
- Spring is only the API shell; the AI layer is separate and optional.
- There is no database, because seeded compute-on-request is reproducible by construction.

**Point at:** `brain/Brain.java` as the orchestrator, and `neuromod/Effects.java` as the single place where chemistry becomes function.

### 3 · How a thought forms (8:00–14:00)

**Show:** `cognition/ThoughtStream.step()`: the rival computation, the `h` line, the adaptation update and the ignition hysteresis. Then in the UI, the *Concept assemblies* chart.

**Say:** "Each line is an assembly: it wins, plateaus, tires through adaptation θ, and hands over to the most associated or most biased rival. That's latching dynamics. Crossing 0.7 is ignition, the conscious content. Hysteresis to 0.45 stops it flickering. We first used summed inhibition: 93% of the time nothing was conscious. Then 30 ms flicker between associated pairs. Max-based competition plus hysteresis fixed both."

**Then:** `Brain.run` step 4, the ignition side effects. Hover a thought block in the timeline to show its *source* tag.

### 4 · Chemistry to function (14:00–18:00)

**Show:** `Effects.of()`, then the inverted-U live:

```bash
for d in 0.3 1.05 2.5; do curl -s -X POST localhost:8090/api/effects \
  -H 'Content-Type: application/json' -d "{\"dopamine\":$d}" | jq .pfcEfficacy; done
# 0.39  0.99  0.05
```

**Say:** "Too little or too much dopamine both take PFC offline: Arnsten's inverted-U. Low serotonin raises negativity bias (0 → 0.44) and cuts adaptation (1.0 → 0.75), and lower adaptation is exactly what makes thoughts sticky. Watch the downstream effect:"

```bash
curl -s -X POST localhost:8090/api/simulate -H 'Content-Type: application/json' \
  -d '{"scenarioId":"depression_like","seed":7,"overrides":{"serotonin":1.0}}' | jq .metrics.ruminationIndex
# 0.59   (0.92 without the override)
```

### 5 · Rhythms and spikes (18:00–22:00)

**Show:** Experiments → Spiking column. Run once at baseline, then with acetylcholine raised; point at the raster and LFP peak. Then Simulate → band-power table for *24 h sleep deprivation*.

**Say:** "Wilson–Cowan nodes sit just inside their limit cycle. More drive raises the frequency: alpha at rest (12.7 Hz), beta on task (14.7 Hz), theta under sleep pressure (6.8 Hz). Our first version pinned every region at the 0.5 saturation ceiling. A drive sweep found the oscillatory regime."

### 6 · AI and RAG (22:00–28:00)

**Show:** retrieval alone, then status, then an answer with sources, then the designer.

```bash
curl -s 'localhost:8090/api/ai/search?q=why+does+stress+make+me+forget&k=3' | jq '.[].section'
# "Hippocampus and memory under stress", "Chronic stress and allostatic load", "Working memory"
curl -s localhost:8090/api/ai/status | jq '{provider, model, retrieval}'
```

**Say:**

- Three rankings fused by RRF, then MMR with a per-document cap: lay words reach mechanism vocabulary through query expansion.
- `LlmProvider` makes Ollama and Claude interchangeable; switching is one flag: `--neurosim.ai.provider=claude`.
- Local models never see JSON-schema descriptions, so the designer prompt spells out fields with an example. Design quality went from a one-word hypothesis to directional predictions.
- Every design passes `validate()` before it runs.

**Then:** Ask AI → *Design experiment* on "If someone with chronic stress starts meditating, does their rumination drop?" (about 16 s), then **Run experiment**.

### 7 · How we know it's right (28:00–32:00)

**Show:** `mvn -q test -Dtest=BrainFindingsTest` in the terminal (about 20 s), and `meditationUnderChronicStressHelpsModestly` in the IDE while it runs.

**Say:** "Math is checked against closed forms; brain behaviour against published findings, as regression tests. The meditation story shows why matched controls matter. Against the original stress scenario, meditation looked harmful — because that scenario's math task was a distraction. With a proper control the effect is real but modest, and practice makes it work: 98% → 94% → 46% rumination."

### 8 · Extending it, then Q&A (32:00–35:00+)

**Show:** the *Extending NeuroSim* table and the scenario snippet.

**Say:** "A new situation is one entry. A new model is one interface. A new metric is one `put` plus one UI line." Close with the roadmap: real connectome, receptor atlases, learned semantics, parameter inference.
