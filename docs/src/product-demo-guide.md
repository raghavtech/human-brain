---
title: NeuroSim — Product Demo Guide
audience: Stakeholders, customers and presenters
summary: What NeuroSim is, who it is for, and a timed 15-minute demo script with talk track.
updated: 2026-11-29
---

## What NeuroSim is

NeuroSim is a brain-emulation lab: pick a situation (stress, a sleepless night, caffeine, alcohol, meditation) and watch an emulated brain think through it, thought by thought. It runs a minute of brain activity in under a second. An AI neuroscientist then explains each result, citing the research.

**The problem it solves.** What we know about how chemistry shapes thinking is scattered across neuroscience, psychology and pharmacology, and it is rarely seen working together. Experiments on people are slow and costly, and they can never change one molecule at a time. NeuroSim changes one variable and shows the effect on thought, memory and brain rhythm in seconds.

**Who it is for.** Researchers who want to test an idea before running a study. Educators and students who need to *see* how stress or sleep loss changes the mind. Product teams in mental wellbeing who want a mechanism-level story behind a feature. Anyone curious about where thoughts come from.

**The one-line pitch:** *Change the brain's chemistry, watch its thoughts change, and ask an AI why.*

## Key capabilities

Five screens cover the whole product. Each one answers a question a user actually asks.

| Screen | What you can do | What you see |
| --- | --- | --- |
| Simulate | Pick one of 20 situations, adjust 9 brain chemicals with sliders, run | The stream of consciousness, colour-coded by mood; an animated brain map; chemistry over time; simulated brain scan (fMRI); brain rhythms |
| Compare | Run several situations side by side with the same random seed | Every metric in one table, plus what the research predicts for each situation |
| Experiments | Run five classic lab experiments | Fear learning and relapse, dopamine and risk-taking, expectation vs evidence in perception, firing neurons, split-second decisions |
| Ask AI | Ask questions about a run, or turn a question into an experiment | A cited answer from a local AI model; an experiment design you can run with one click |
| Blueprint | Explore how the emulator maps onto the brain | Architecture diagram, how a thought forms, brain-region-to-software map |

**What makes it different**

- **Thoughts, not just signals.** Most brain simulators stop at neurons or brain waves. NeuroSim also shows *what the brain is thinking about* and why each thought appeared: a sense, a goal, a memory, an emotion, or an association.
- **Cause and effect run both ways.** A worrying thought raises stress hormones; the hormones then weaken focus and memory, which changes the next thought.
- **Checked against science.** Every situation lists what the research predicts. 31 automated tests confirm the model still reproduces known findings.
- **Private by default.** The AI runs on a local model, so questions and results never leave the machine.

## Use cases

Pick the one or two rows that match your audience and lead with their example question.

| Audience | How they use NeuroSim | Example question they can answer in a minute |
| --- | --- | --- |
| Researchers | Test a mechanism before committing to a study; generate hypotheses with predicted outcomes | "If serotonin is restored but dopamine is not, does rumination resolve?" |
| Educators and students | Show, not tell, how chemistry shapes attention, memory and mood | "Why do I forget things when I'm stressed?" |
| Wellbeing product teams | Ground features (focus, sleep, meditation) in a mechanism story | "Does meditation help someone who is chronically stressed, and does practice matter?" |
| Clinicians in training | Explore research-level caricatures of depression, anxiety, ADHD and PTSD-like fear | "Why does fear come back after exposure therapy?" |
| Pharmacology learners | See what a drug's receptor action does to thought, rhythm and memory | "What do caffeine, alcohol and psychedelics each change, and how?" |

For clinical audiences, say early that the profiles are research models, not diagnostic tools (see *Positioning and honest limits*).

## Demo setup checklist

Start everything 10 minutes early. The first AI answer after a restart is the slowest, because the model has to load into memory.

- [ ] Start the Ollama app and check both models are installed: `ollama list` should show `qwen2.5:14b` and `nomic-embed-text`
- [ ] Start the backend: `cd backend && java -jar target/neurosim-backend-0.1.0.jar` (wait for "Started NeuroSimApplication", port 8090)
- [ ] Start the frontend: `cd frontend && npm start`, then open http://localhost:4200
- [ ] Pre-warm the AI: on Ask AI, ask "How does a thought form?" and wait for the answer (20–40 s the first time)
- [ ] Check the AI badge reads **Local model · qwen2.5:14b** (not "offline")
- [ ] Keep **Seed = 7** and **Duration = 60 s** everywhere, so the numbers on screen match this script
- [ ] Set browser zoom to 90% and full screen; silence notifications
- [ ] Open a second tab with http://localhost:4200/?scenario=acute_stress&autorun as a backup for the stress scene

**If something goes wrong**

- AI is slow or stuck: say "the model is running on this laptop, not in the cloud" and move on; come back to the answer later. Without the model, the same screen answers instantly from retrieved evidence.
- A run shows different numbers: check the seed is 7 and the duration is 60 s.
- The backend is down: restart it (about 5 seconds); the frontend keeps its state.

## Demo script (15 minutes)

Seven scenes tell one story: a mind at rest, under pressure, chemically changed, sleepless, then helped by practice, and finally explained by AI. Every number below appears on screen with seed 7 and a 60-second run.

### Scene 1 · The hook (0:00–1:00)

**Do:** Simulate tab. Situation: *Resting wakefulness*. Click **Run simulation**.

**Say:** "This is an emulated brain sitting quietly for one minute. Each coloured block up here is one conscious thought: red is negative, teal is positive. We just simulated a minute of a brain thinking, in under a second."

**Point at:** the Stream of consciousness bar and its source counts (sensory, associative, memory, emotional).

### Scene 2 · A mind at rest vs a mind at work (1:00–3:00)

**Do:** Hover a few thought blocks to show each one's source. Then switch to *Focused problem solving* and run.

**Say:** "At rest the mind wanders: 12 different thoughts in a minute, each lasting about 1.3 seconds, drifting through memories and feelings. Now give it a math problem. 96% of the time it stays on the task. Watch the orange cues on the top row: an email, some music, a friend. Each one pulls attention for a moment, then the goal wins back."

**Point at:** the Goal focus card (96%); the top row of cues; the blue task blocks.

### Scene 3 · Stress takes the wheel (3:00–5:30)

**Do:** Situation: *Acute stress (deadline + boss)*. Run.

**Say:** "Same task, but now a deadline lands at 10 seconds and the boss at 25. Watch noradrenaline (the green line) spike, and cortisol climb slowly behind it. The brain's control centre loses its grip: the blue line in Functional state is prefrontal control, and it falls. Look at the thoughts after 10 seconds: failure, embarrassment. Goal focus collapses from 96% to 26%. Working memory shrinks to about 2 slots. In a memory test, this brain recalls only 58% of new information."

**Point at:** the red shaded threat band in the Neuromodulators chart; the thought stream turning red; cards for Goal focus (26%), WM capacity (2.09), Memory probe (58%).

### Scene 4 · Change one molecule (5:30–7:30)

**Do:** Situation: *Depression-like profile*. Run. Then drag **Serotonin** to 1.00, watch the predicted-effects panel update, and run again.

**Say:** "This profile has low serotonin and dopamine. 92% of the time it's stuck on negative thoughts, each lasting 3 seconds instead of 1.3: the thoughts are sticky. Now restore only serotonin. Rumination drops to 59%, and thoughts move at a normal pace again. We tried restoring only dopamine too: it doesn't help. That's a testable hypothesis, produced in under a minute."

**Point at:** the Negativity bias and Thought fatigue bars moving as you drag; Rumination 92% → 59%; Dwell per thought 3.06 s → 1.36 s.

### Scene 5 · A sleepless night, and coffee (7:30–9:30)

**Do:** Compare tab. Untick everything, then tick *Focused problem solving*, *24 h sleep deprivation* and *Sleep deprivation + caffeine*. Run comparison. Pick the metric **Lapses**, then **Cortical rhythm**.

**Say:** "After a sleepless night the mind goes blank 21% of the time: attentional lapses, exactly what sleep labs measure. Brain rhythm slows from 14.7 to 6.8 Hz. Add caffeine, which blocks the sleep-pressure molecule adenosine, and lapses fall to 5%."

**Point at:** the Lapses bars (4%, 21%, 5%); Cortical rhythm; the *What the literature predicts* panel underneath.

### Scene 6 · Does meditation help under chronic stress? (9:30–12:00)

**Do:** Still on Compare. Tick *Chronic stress, sitting quietly*, *Meditation during chronic stress* and *Experienced meditator under chronic stress*. Run. Show **Rumination**, then **Goal focus**, then **Wandering noticed**.

**Say:** "Three people with the same stressful life and the same intrusive worries. Sitting idle: 98% rumination. A beginner meditating: barely better, 94%, because stress has taken the brain's control centre offline. An experienced meditator: 46%. Their attention stays on the breath 48% of the time instead of 4%. They notice their mind wandering about 10 times a minute and bring it back. Practice is what makes meditation work under stress."

**Point at:** Rumination bars (98%, 94%, 46%); Goal focus (4% vs 48%); Wandering noticed (0 vs 10).

### Scene 7 · Ask the AI why (12:00–14:00)

**Do:** Simulate tab. Run *Experienced meditator under chronic stress*, then click **Ask the AI neuroscientist about this run**. While it answers, open "sources retrieved".

**Say:** "The AI reads this run's numbers, retrieves passages from a curated neuroscience library and writes an explanation with citations. It runs on a model on this laptop, so nothing leaves the machine. It also separates what the model did from what studies show in people."

**Point at:** the badge *Local model · qwen2.5:14b*; the citation numbers like [2] in the answer; the expanded sources.

### Scene 8 · Close (14:00–15:00)

**Say:** "In 15 minutes we changed stress, sleep, chemistry and practice, and watched thoughts change, with the research alongside. NeuroSim is a tool for exploring mechanisms and forming hypotheses, not a diagnostic. Where would you like to point it next?"

**Do:** Leave the Blueprint tab on screen for questions.

## Anticipated questions

Keep answers short, and offer to show rather than tell: most answers are one click away.

| Question | Suggested answer |
| --- | --- |
| Is this a real human brain? | No. A human brain has about 86 billion neurons and its full wiring is unknown. NeuroSim links three established kinds of brain model so chemistry, rhythms and thoughts interact. It is built for exploring mechanisms. |
| How do you know the results are right? | Each situation lists what research predicts, and 31 automated tests check the model still reproduces known findings: stress harms focus, sleep loss causes lapses, practice helps meditation. The directions are solid; the exact percentages are illustrative. |
| Can it diagnose me or predict my behaviour? | No. The clinical-like profiles are research caricatures, not diagnostic tools, and the AI is told to say so. |
| Where does the AI get its answers? | From a curated library of neuroscience notes with references. It must cite them and keep model results separate from human evidence. |
| Does my data leave the machine? | No. The AI model runs locally through Ollama. A cloud model (Claude) is an optional setting. |
| Can we add our own situation, for example a new drug or a workplace scenario? | Yes. A situation is a chemistry profile plus a timeline of events; developers add one in a few lines. |
| Why do numbers differ between runs? | Brains are noisy, so the model is too. The seed fixes the randomness; comparisons use the same seed so only the situation differs. |
| How fast is it? | A 60-second brain runs in roughly 0.3–0.7 seconds on a laptop. AI answers take 15–40 seconds on the local model. |

## Positioning and honest limits

Say the limits before the audience asks; it makes the strengths more credible.

**Say it like this:** "NeuroSim is a mechanism explorer. It shows how known brain processes interact, so you can form and test hypotheses fast. It is not a replica of a person, and it does not diagnose anyone."

- **Simplified by design.** 15 brain regions, 34 concepts and 9 chemicals: enough to show the mechanisms, far fewer than a real brain.
- **Directions are reliable; magnitudes are illustrative.** The model is tuned to reproduce the *direction* of published findings, not fitted to a dataset. Present percentages as "in the model".
- **Clinical profiles are caricatures.** Depression, anxiety and ADHD are not caused by a single chemical. The profiles explore mechanisms, nothing more.
- **The AI can make small mistakes.** The local model occasionally mis-states a detail or misplaces a citation. The sources are always shown so claims can be checked.
- **Not medical advice.** The app's footer says so, and the AI is instructed to refer personal health questions to a clinician.
