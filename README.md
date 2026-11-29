# NeuroSim: a multi-scale brain emulation lab

![NeuroSim: a glowing emulated brain releasing thoughts (a coffee cup, a beach, a clock, a house) while a researcher adjusts brain-chemistry controls](docs/assets/images/neurosim-hero.jpg)

*Change the brain's chemistry, watch its thoughts change, and ask an AI why.*

A Java/Spring Boot simulation engine and Angular UI for studying how thoughts form and how brain chemistry, stress, sleep, drugs and clinical-like profiles change them. The model runs at three linked levels: spiking neurons, a 15-region whole-brain model, and a cognitive layer where thoughts are competing attractors. A neuromodulator system connects all three. A RAG-grounded AI advisor (a local model via Ollama by default, or Claude) explains the results and designs new experiments.

See **[BLUEPRINT.md](BLUEPRINT.md)** for the architecture, the equations and the validation strategy.

## Persona Lab: watch a person's thoughts change with their world

The first tab of the app. Pick a (fictional) person, set their world, and watch their stream of thought form:

- **Three sample personas** in `backend/src/main/resources/personas/`: Maya (night-shift ICU nurse, grieving her grandmother), Leo (anxious final-year student) and Harold (retired teacher and widower who meditates). Each has a personality, sensitivities, 9–10 people, 8–9 places, foods, 28–30 tagged memories and 5 preset scenes.
- **Scene editor:** where they are, who's there, season, weather, temperature, time of day, hunger and food, noise, sleep, caffeine and activity (rest, work, social, exercise, commute, meditate).
- **What you see:** the thought chain; which memories surfaced and *what brought them back* (same place, a person present, the rain, the smell of a food); what's on their mind; and how each part of the surroundings shifted their brain chemistry.
- **Compare two scenes:** copy A to B, change one thing, and see exactly what that change did to their mind.
- **Your own persona:** download a sample as a template, edit it, and load it back (validated, never stored). Keep personas fictional; the results are plausible dynamics under known mechanisms, not predictions about real people.
- Deep links for demos: `http://localhost:4200/?persona=maya&preset=0&compare=1&run`.

**Documentation explorer:** open [`docs/index.html`](docs/index.html) in a browser for the *Product Demo Guide* (stakeholders, 15-minute demo script) and the *Technical Deep Dive* (architects and developers, 35-minute demo script). Both have section navigation, search, remembered checklists and a presenter timer. Sources are in `docs/src/`; rebuild with `cd docs && npm install && npm run build`.

## Run it

Requirements: Java 17+, Maven, Node 20+.

```bash
# 1. backend (port 8090)
cd backend
mvn spring-boot:run            # or: mvn package && java -jar target/neurosim-backend-0.1.0.jar

# 2. frontend (port 4200; proxies /api to :8090)
cd frontend
npm install
npm start
```

Then open http://localhost:4200. To share a specific run, use a deep link: `http://localhost:4200/?scenario=acute_stress&autorun`.

### AI advisor: local models (default) or Claude
By default the AI tab runs **fully locally through [Ollama](https://ollama.com)**:

```bash
ollama pull qwen2.5:14b          # answers + experiment design (JSON-schema constrained)
ollama pull nomic-embed-text     # neural embeddings for RAG retrieval
```

Settings live in `backend/src/main/resources/application.properties`:

| Property | Default | Meaning |
|---|---|---|
| `neurosim.ai.provider` | `ollama` | `ollama` (local) or `claude` |
| `neurosim.ai.ollama.model` | `qwen2.5:14b` | any chat model you have pulled |
| `neurosim.ai.ollama.context` | `8192` | context window (`num_ctx`) |
| `neurosim.ai.embeddings` | `ollama` | `ollama` (neural) or `hashed` (no model) |
| `neurosim.ai.ollama.embed-model` | `nomic-embed-text` | embedding model |
| `neurosim.ai.claude.model` | `claude-opus-5-5` | used when `provider=claude`; needs `ANTHROPIC_API_KEY` or `ant auth login`; enables server-side refusal fallback |

Override without editing the file: `java -jar target/neurosim-backend-0.1.0.jar --neurosim.ai.ollama.model=llama3.2:3b`.
If no model is reachable, the AI tab still answers offline from retrieved evidence and the run's metrics. Set `neurosim.ai.enabled=false` to force this.

## Test

```bash
cd backend && mvn test     # 28 tests: math vs closed forms, 10 literature findings, RAG + REST API
cd frontend && npx ng build
```

## Layout

```
backend/src/main/java/com/neurosim/
  math/        FFT, Welch PSD, Kuramoto, entropy, Lempel–Ziv, linear algebra
  neuromod/    neuromodulator kinetics and Effects (chemistry → function)
  neuron/ synapse/ circuit/   Level 1: Izhikevich/LIF, STDP, cortical column
  mass/        Level 2: connectome, Wilson–Cowan network, Balloon BOLD
  cognition/   Level 3: thought stream, working memory, hippocampus, amygdala, basal ganglia, DDM, predictive coding
  brain/       Brain integrator, environments, scenario library
  experiment/  fear conditioning, dopamine bandit, perception, column, decision, comparison
  rag/ ai/     hybrid retriever (BM25 + vectors, RRF, MMR) and the Claude advisor
  api/         REST controllers
backend/src/main/resources/knowledge/   neuroscience knowledge base for RAG
frontend/src/app/                        Angular 22 UI (signals, standalone components, SVG/canvas charts)
```

*Research and education tool. These are simplified models, not medical advice.*
