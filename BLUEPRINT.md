# NeuroSim Blueprint: emulating the brain in software

This document describes how NeuroSim models a brain, the mathematics behind each part, how the parts connect, how the model is checked against real neuroscience, and how it could grow toward data-driven emulation.

> **Scope.** A human brain has ~86 billion neurons and 10¹⁴–10¹⁵ synapses. Its full wiring is unknown. The largest maps so far are one cubic millimetre of human cortex and the whole fruit-fly brain. NeuroSim therefore does **not** copy a specific brain. It links three established levels of brain modelling so that a change at one level (a molecule) shows up at the others (rhythms, memories, thoughts). Use it to test hypotheses about mechanisms. It is not a replica of a person, and its clinical-like profiles are not diagnostic tools.

---

## 1. Architecture

```
┌──────────────────────────── Level 3 · Cognitive architecture (10 ms ticks) ─────────────────────────────┐
│ ThoughtStream (latching attractors + global-workspace ignition)                                          │
│ WorkingMemory (PBWM, DA-gated, ~4 slots) · Hippocampus (DG separation, CA3 completion, CA1 read-out)     │      ┌──────────────────────┐
│ Amygdala (Rescorla–Wagner + vmPFC extinction) · BasalGanglia (OpAL) · DriftDiffusion · PredictiveCoder   │◄────►│ NeuromodulatorSystem │
└───────────────────────────────▲──────────────────────────────────────────────────────────────────────────┘      │ DA 5-HT NE ACh       │
                                │ region drives / activity read-out                                                │ cortisol adenosine   │
┌───────────────────────────────▼──────── Level 2 · Whole-brain neural mass (0.5 ms) ──────────────────────┐◄────►│ GABA/Glu tone 5-HT2A │
│ 15 Wilson–Cowan E/I regions · Connectome with conduction delays · Balloon–Windkessel BOLD                │      │  → Effects (gain,    │
└──────────────────────────────────────────────────────────────────────────────────────────────────────────┘      │  noise, precision,   │
┌──────────────────────────────────────── Level 1 · Spiking microcircuit (1 ms) ───────────────────────────┐◄────►│  PFC/HPC efficacy…)  │
│ Izhikevich RS pyramidal + FS interneurons · AMPA/NMDA/GABA kinetics · STDP · three-factor DA learning    │      └──────────────────────┘
└──────────────────────────────────────────────────────────────────────────────────────────────────────────┘
          ▲
          │  AI layer: HybridRetriever (BM25 + hashed TF-IDF + nomic embeddings, RRF, MMR) → NeuroAdvisor (local LLM or Claude) → explanations
          │            and experiment designs, validated before they run
```

| Package | Responsibility |
|---|---|
| `math` | FFT, Welch PSD, Hilbert phase, Kuramoto synchrony, correlation, entropy, Lempel–Ziv complexity, linear solve |
| `neuromod` | Neuromodulator kinetics and the `Effects` that turn chemistry into function |
| `neuron`, `synapse`, `circuit` | Level 1 spiking models |
| `mass` | Level 2 connectome, Wilson–Cowan network, BOLD |
| `cognition` | Level 3 modules |
| `brain` | `Brain` integrator, `Environment` timelines, `ScenarioLibrary` |
| `experiment` | Classic lab paradigms (fear, bandit, perception, column, decision, scenario comparison) |
| `rag`, `ai` | Retrieval-augmented explanation and experiment design |
| `api` | REST endpoints for the Angular UI |

---

## 2. Neuromodulators: the shared control layer

Each modulator relaxes toward a set point and is pushed by events:

  dx/dt = (x_set − x)/τ_x + release_x(threat, reward-prediction error, novelty)

Adenosine follows Borbély's sleep-pressure process: awake, dS/dt = (1−S)/18.2 h; asleep, dS/dt = −S/4.2 h.

`Effects.of(state)` maps chemistry to function. These are the only paths by which chemistry influences the rest of the model, so every assumption is visible in one file:

| Effect | Formula (sketch) | Basis |
|---|---|---|
| PFC efficacy | U(DA) · U(NE) · U(cortisol) · (1 − 0.9·sleep) · (1 − 0.6·GABA excess) · glutamate | Arnsten 2009 inverted-U |
| Hippocampal efficacy | U(cortisol) · (1 − 0.7·sleep) · (1 − 0.9·GABA excess) · ACh factor | Diamond 2007; White 2003 |
| Cortical gain | 1 + 0.35(NE−1) + 0.2(ACh−1) − 0.8·sleep | Servan-Schreiber 1990 |
| Negativity bias | 0.8(1 − 5-HT) + 0.25(cortisol − 1) | Harmer 2009 |
| Adaptation | 0.55 + 0.45·5-HT (low serotonin → "sticky" thoughts) | Clarke 2004 |
| Sensory / prior precision | ACh·(0.7 + 0.3·NE) / 1/(1 + 3·5-HT2A) | Yu & Dayan 2005; REBUS |
| Noise | rises with adenosine, 5-HT2A, extreme NE, low DA | — |

U(x) = exp(−(x − x*)²/2w²) is a Gaussian inverted-U: too little or too much of a modulator both hurt.

---

## 3. Level 1: spiking microcircuit

- **Izhikevich neurons:** v̇ = 0.04v² + 5v + 140 − u + I; u̇ = a(bv − u); when v ≥ 30, reset v ← c, u ← u + d. Neuron types: RS, IB, CH, FS, LTS, TC and RZ, with per-cell variability.
- **Synapses:** exponential current kinetics (AMPA 5 ms, NMDA 100 ms, GABA-A 6 ms, GABA-B 150 ms).
- **STDP:** pre-before-post strengthens a synapse (+A₊·x_pre); post-before-pre weakens it (−A₋·x_post).
- **Three-factor learning:** the STDP change first goes into an eligibility trace ė = −e/τ_e + STDP, and dopamine turns it into a weight change, Ẇ = η·DA·e. This solves the distal-reward problem.
- **Column:** 80% excitatory and 20% inhibitory neurons, with charge matched to Izhikevich (2003). Acetylcholine strengthens thalamic input and weakens recurrent E→E connections. Norepinephrine scales input gain. Adenosine hyperpolarises the cells.
- **Outputs:** spike rasters, firing rates, CV of inter-spike intervals, synchrony, LFP spectrum and LZ complexity.

## 4. Level 2: whole-brain neural mass

Each of the 15 regions is a Wilson–Cowan pair of excitatory (E) and inhibitory (I) populations:

  τ_E Ė = −E + (1−E)·S_E(c₁E − c₂I·gaba + g·(G·Σ_j C_ij E_j(t − d_ij) + P + drive) + ξ)
  τ_I İ = −I + (1−I)·S_I(c₃E − c₄I)

- Regional gain g depends on each region's receptor profile; for example, the PFC gain uses PFC efficacy and the amygdala gain uses cortisol and NE.
- Conduction delays d_ij grow with schematic distance.
- The baseline drive sits just inside the limit cycle, so resting cortex oscillates at about 10–13 Hz (alpha). More drive raises the frequency into beta; sleep pressure and sedation slow it to theta.
- BOLD comes from the Balloon–Windkessel model (Friston 2003).

## 5. Level 3: cognition and thought formation

**ThoughtStream** is the core model of how a thought forms:

  τ_m ṁ_k = −m_k + σ(β[g(w_s m_k + w_a Σ_j A′_kj m_j) − w_i·max_{j≠k} m_j − w_p Σ m − θ_k + b + I_k − x₀]) + ξ
  τ_a θ̇_k = −θ_k + α·adapt·m_k

The bias I_k for each concept sums:
- senses (× sensory precision)
- PFC goals (× efficacy^1.5)
- working memory
- hippocampal recall
- negativity bias and learned fear
- default-mode self-relevance
- dopamine-driven reward seeking

Lateral (max) inhibition makes one assembly win. When it passes 0.7 it **ignites** (global workspace) and holds the workspace until it falls below 0.45 (hysteresis). Ignition triggers four things:
- working-memory gating
- hippocampal encoding of the (previous, current) pair and recall cued by the current concept
- amygdala appraisal, which feeds threat into the neuromodulator system
- a reward check, which produces a reward-prediction error and therefore dopamine

Adaptation tires the winner after about one second, and the next most associated or most strongly biased assembly takes over. This produces a stream of thought (Treves's latching dynamics). Each thought is tagged with its source: sensory, goal-directed, memory, emotional, associative, replay or dream.

The other cognitive modules:

| Module | Model |
|---|---|
| WorkingMemory | capacity 1 + round(3·pfc); gate probability σ(4(relevance + 0.5·DA_phasic + 0.3·\|valence\| − 0.3)); decay τ = 2 + 6·pfc s |
| Hippocampus | DG: 5× expansion with 5% k-winners-take-all; CA3: covariance Hopfield; CA1: hetero-associative read-out; stress makes encoding and recall noisy |
| Amygdala | R = max(0, V − pfc·E); acquisition when the prediction error δ > 0; extinction memory E grows when δ < 0 and decays over days (spontaneous recovery) |
| BasalGanglia | OpAL: Go/NoGo weights updated by ±δ; tonic DA tilts both choice (β_G vs β_N) and learning (Frank 2004) |
| DriftDiffusion | dx = v dt + σ dW to bounds ±a; validated against P(correct) and E[decision time] closed forms |
| PredictiveCoder | μ̇ = Π_s Wᵀ(x − Wμ) − Π_p(μ − μ₀); converges to the Bayesian posterior (tested) |

Sleep: senses are gated, and the hippocampus replays stored episodes, which bias the thought stream ("dreaming" draws on recent waking content).

---

## 6. Validation strategy

Each layer is tested in a different way:

1. **Mathematics against closed forms** (`MathAndModelTest`): FFT round trip and peak frequency, LIF firing rate against its f–I formula, DDM accuracy and RT against analytic results, predictive coding against the exact posterior, DG decorrelation, CA3 pattern completion, the PFC inverted-U, and entropy/LZ behaviour.
2. **Qualitative findings as regression tests** (`BrainFindingsTest`). Ten published effects must hold:
   - tasks suppress the DMN
   - stress lowers goal focus, memory and working-memory capacity
   - the depression profile ruminates, with longer dwell and fewer positive thoughts
   - sleep loss causes lapses and EEG slowing, and caffeine partly rescues them
   - a stimulant restores focus in the ADHD profile
   - psychedelics raise entropy; alcohol lowers complexity and memory
   - meditation reduces rumination
   - stress increases the return of fear after extinction
   - dopamine increases risk seeking
3. **Each scenario lists its expected results** (`Scenario.expectations`), and the Compare page shows them next to the measured metrics.

If parameter tuning breaks a finding, the build fails.

## 7. AI layer (RAG + Claude)

- **Knowledge base:** 12 curated markdown notes with primary references (`backend/src/main/resources/knowledge`). They are split by section into 57 chunks, with paragraph overlap.
- **Retrieval:**
  1. Domain query expansion (for example "stress" also searches cortisol, HPA and norepinephrine).
  2. Three rankings: BM25 keyword scoring, dense 2048-dimension signed-hashing TF-IDF vectors (word unigrams, bigrams and character 4-grams), and neural `nomic-embed-text` embeddings served locally by Ollama (768 dimensions, with `search_document:`/`search_query:` prefixes).
  3. Reciprocal-rank fusion of the rankings (k = 60; the neural channel weighted 1.5×). If Ollama is down, retrieval continues with the other two.
  4. Maximal-marginal-relevance re-ranking (λ = 0.75), with at most two passages per document so answers draw on several sources.
- **Generation:** behind an `LlmProvider` interface. The default is `OllamaProvider`: a local model (`qwen2.5:14b`) via `/api/chat`. `ClaudeProvider` uses `claude-opus-5-5` through the official Java SDK, with medium effort and server-side refusal fallback. The system prompt requires [n] citations and keeps model results separate from human evidence.
- **Experiment designer:** structured output (`ExperimentDesign`). Ollama constrains decoding with a JSON schema; because local models never see the schema's field descriptions, the prompt also spells out each field and gives a worked example. Claude uses typed structured outputs. It is always validated before it runs: scenario ids are checked, modulator names filtered, and levels and duration clamped.
- **Offline mode:** without credentials, the same retrieval plus `MetricInterpreter` produces an evidence-based answer.
- **Swappable embedder:** Neural embedders implement `TextEmbedder` (`OllamaEmbedder` is included), so other embedding models can be added without changing the retriever.

## 8. Running experiments

| Question | How |
|---|---|
| How does situation X change thinking? | Simulate tab: pick a scenario and run. Read the thought stream, metrics and chemistry. |
| What does one molecule do? | Change one slider; the effects preview updates live. Run again with the same seed so only the chemistry differs. |
| Which situations differ, and how? | Compare tab, same seed for all. |
| Mechanism-level experiments | Experiments tab: fear and extinction, dopamine and risk, predictive perception, spiking column, decisions. |
| "What would happen if…?" | Ask AI → Design experiment → Run experiment (experiment and control run side by side). |
| Programmatic | REST: `POST /api/simulate {scenarioId, durationSec, seed, overrides}`; `/api/compare`; `/api/experiments/{fear,bandit,perception,column,decision}`; `/api/ai/{ask,design,search}` |

To add a situation, add an entry to `ScenarioLibrary` (set points, threat sensitivity, event timeline, expectations). To add a concept, add it to `ConceptWorld.DEFAULT` and `LINKS`.

## 9. Roadmap toward data-driven emulation

1. **Real connectome:** replace the qualitative matrix with an HCP diffusion-MRI parcellation (for example Schaefer-100) and its tract lengths, then fit the global coupling G to resting-state fMRI functional connectivity.
2. **Receptor maps:** set regional gains from PET receptor-density atlases (Hansen et al. 2022) instead of hand-written cases.
3. **Learned semantics:** generate concepts and associations from text embeddings or word-association norms (SWOW), so the vocabulary has thousands of concepts.
4. **Parameter inference:** fit free parameters with approximate Bayesian computation or simulation-based inference against behavioural datasets (mind-wandering sampling, PVT lapses, fear-extinction curves).
5. **Scale Level 1:** move spiking columns to GPU (or export to NEST/Brian2) and embed one column per cortical region, with the neural mass acting as the mean field for the rest.
6. **Plasticity over days:** enable three-factor learning in the cognitive layer so associations change with experience, and add sleep-dependent consolidation from hippocampus into `ConceptWorld`.
7. **Individualisation (research only):** fit set points to an individual's EEG/fMRI and questionnaire data, with clear ethical review.
