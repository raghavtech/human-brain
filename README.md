# NeuroSim: a multi-scale brain emulation lab

![NeuroSim: a glowing emulated brain releasing thoughts (a coffee cup, a beach, a clock, a house) while a researcher adjusts brain-chemistry controls](docs/assets/images/neurosim-hero.jpg)

*Change the brain's chemistry, watch its thoughts change, and ask an AI why.*

A Java/Spring Boot simulation engine and Angular UI for studying how thoughts form and how brain chemistry, stress, sleep, drugs and clinical-like profiles change them. The model runs at three linked levels: spiking neurons, a 15-region whole-brain model, and a cognitive layer where thoughts are competing attractors. A neuromodulator system connects all three. A RAG-grounded AI advisor (a local model via Ollama by default, or Claude) explains the results and designs new experiments.

See **[BLUEPRINT.md](BLUEPRINT.md)** for the architecture, the equations and the validation strategy.

## Persona Lab: watch a person's thoughts change with their world

The first tab of the app. Pick a (fictional) person, set their world, and watch their stream of thought form:

- **Three sample personas** in `backend/src/main/resources/personas/`: Maya (night-shift ICU nurse, grieving her grandmother), Leo (anxious final-year student) and Harold (retired teacher and widower who meditates). Each has an illustrated portrait (`frontend/public/avatars/`), a personality, sensitivities, 9–10 people, 8–9 places, foods, 28–30 tagged memories and 5 preset scenes.
- **Scene editor:** where they are, who's there, season, weather, temperature, time of day, hunger and food, noise, sleep, caffeine and activity (rest, work, social, exercise, commute, meditate).
- **What you see:** the thought chain; which memories surfaced and *what brought them back* (same place, a person present, the rain, the smell of a food); what's on their mind; and how each part of the surroundings shifted their brain chemistry.
- **Compare two scenes:** copy A to B, change one thing, and see exactly what that change did to their mind.
- **Your own persona:** download a sample as a template, edit it, and load it back (validated, never stored). Keep personas fictional; the results are plausible dynamics under known mechanisms, not predictions about real people.
- **A day in the life:** run several scenes (waking, dinner, commute, shift, ride home) through *one continuous mind*. Each part of the day gets its own mood, themes, memories and chemistry; slow chemicals carry over and clear with the real hours in between, so a stressful exam still shows at lunch but has faded by the evening.
- **Inner monologue:** the local model narrates a run (or one part of a day) in the first person, following the simulated thought sequence and grounded in a fact sheet about the persona so it cannot contradict who people are or when memories happened. A template narrator takes over when no model is available. Always labelled as illustrative.
- **Learned associations:** the local embedding model links a persona's concepts that are unusually similar (e.g. *Planting the plum tree with Margaret* ↔ *Teaching Lily to plant beans*), adding about 30 links to the hand-written ones. Browse them in the persona panel; toggle them per run.
- **Add something to their day (what-if):** type what happens, e.g. *"1 hr cardio at 6pm; a call from an old friend after dinner; missed breakfast"*. Choose when: from the text, at a set time, or after a chosen part of the day. The app runs the day with and without the change (same person, same seeds, averaged over 3 runs) and shows the effect part by part. Parts before the change stay identical; added parts are highlighted; changes within run-to-run variation are marked. After-effects fade over real hours: exercise calms for hours, bad news keeps resurfacing, a call leaves an afterglow, a missed meal leaves hunger until the next one. Rules handle the common cases (exercise, walks, meals, missed meals, coffee or none, calls, visits, naps, news, life events such as "lost his job"), and the local model interprets other wording into a validated event. Remove an event to re-run without it, or *Keep in their life* to save that version of the person and build on it.
- **Remove or change parts of the day:** type *"football is cancelled"*, *"Sam can't make dinner"*, *"dinner alone"*, *"Priya joins the walk"*, *"move dinner to 21:00"*, *"the exam goes badly"* or *"football in the sunshine"*, or press × on a part to remove it. A cancelled part becomes time at home on their own (with a small "plans fell through" dip if it was social or exercise). A part that goes badly or well keeps coming back to mind for hours. Parts you edit by hand in the scene editor are marked; *Compare with the original day* shows what your edits did, and anything you add is compared against the original day too.
- **History (SQLite):** every run (scene, comparison, day, what-if) is kept in a local database with its inputs and a summary. Click one in the *History* list to replay it; the same seeds give the same result, and narrations written for it come back too. Saved versions of personas appear under *Saved versions*.
- Deep links for demos: `http://localhost:4200/?persona=maya&preset=0&compare=1&run` or `?persona=leo&day=0&run`.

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

### Local database
History, saved persona versions, narrations and the learned-association cache live in one SQLite file, `backend/data/neurosim.db`, created on first start and git-ignored. Nothing leaves your machine. Move it with `--neurosim.db.path=/some/where/neurosim.db`, or delete the file to start fresh. Tests use their own throwaway copy in `backend/target/`.
REST: `GET /api/history?personaId=&kind=&limit=`, `GET|DELETE /api/history/{id}`, `GET /api/history/stats`, `POST /api/personas/saved`, `DELETE /api/personas/saved/{id}`.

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
cd backend && mvn test     # 59 tests: math vs closed forms, literature findings, RAG + REST API, personas, days, what-ifs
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
  persona/     personas, scene compiler, day simulator, what-if events (EventParser, DayModifier)
  store/       SQLite history: runs, saved personas, narrations, learned-link cache
  api/         REST controllers
backend/src/main/resources/knowledge/   neuroscience knowledge base for RAG
frontend/src/app/                        Angular 22 UI (signals, standalone components, SVG/canvas charts)
```

*Research and education tool. These are simplified models, not medical advice.*
