package com.neurosim.brain;

import com.neurosim.brain.Environment.Event;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ready-made situations spanning everyday states, stressors, sleep, pharmacology and clinical-like profiles. */
public final class ScenarioLibrary {
    private ScenarioLibrary() {}

    private static final List<String> MATH = List.of("math problem", "idea", "solution");
    private static final List<String> SOLVED = List.of("solution");

    private static List<Event> focusedWork(double dur) {
        List<Event> e = new ArrayList<>();
        e.add(Event.task(2, dur, 0.9, MATH, SOLVED));
        e.add(Event.cue(2, 4, "math problem", 0.8));
        // everyday distractors: notifications, background music, a passing friend, hunger
        e.add(Event.cue(dur * 0.25, dur * 0.25 + 1.5, "email", 0.6));
        e.add(Event.cue(dur * 0.45, dur * 0.45 + 1.5, "music", 0.6));
        e.add(Event.cue(dur * 0.65, dur * 0.65 + 1.5, "friend", 0.6));
        e.add(Event.cue(dur * 0.85, dur * 0.85 + 1.5, "hunger", 0.6));
        return e;
    }

    private static List<Event> restingDay(double dur) {
        List<Event> e = new ArrayList<>();
        e.add(Event.cue(5, 7, "coffee", 0.5));
        e.add(Event.cue(dur * 0.4, dur * 0.4 + 2, "music", 0.5));
        e.add(Event.cue(dur * 0.7, dur * 0.7 + 2, "friend", 0.5));
        return e;
    }

    private static List<Event> stressfulWork(double dur) {
        List<Event> e = focusedWork(dur);
        e.add(Event.cue(10, 12, "deadline", 0.8));
        e.add(Event.cue(25, 27, "boss", 0.8));
        e.add(Event.cue(40, 42, "email", 0.6));
        e.add(Event.threat(10, dur, 0.6));
        return e;
    }

    /** Intrusive worries during 60 s of sitting; with {@code meditate}, attention is anchored on the breath. */
    private static List<Event> stressIntrusions(boolean meditate) {
        List<Event> e = new ArrayList<>();
        if (meditate) {
            e.add(Event.task(2, 60, 0.85, List.of("breath"), List.of()));
            e.add(Event.cue(2, 4, "breath", 0.6));
        }
        e.add(Event.cue(12, 13.5, "deadline", 0.6));
        e.add(Event.cue(28, 29.5, "boss", 0.6));
        e.add(Event.cue(44, 45.5, "money worries", 0.6));
        e.add(Event.threat(2, 60, 0.2));
        return e;
    }

    /** 60 s of sitting after a sleepless night: bodily sleepiness cues and one worry; optionally meditating on the breath. */
    private static List<Event> sleepySitting(boolean meditate) {
        List<Event> e = new ArrayList<>();
        if (meditate) {
            e.add(Event.task(2, 60, 0.85, List.of("breath"), List.of()));
            e.add(Event.cue(2, 4, "breath", 0.6));
        }
        e.add(Event.cue(15, 16.5, "tired", 0.6));
        e.add(Event.cue(35, 36.5, "bed", 0.6));
        e.add(Event.cue(50, 51.5, "deadline", 0.5));
        return e;
    }

    public static final Map<String, Scenario> ALL = new LinkedHashMap<>();

    private static void add(Scenario s) { ALL.put(s.id(), s); }

    static {
        add(new Scenario("baseline_rest", "Resting wakefulness (mind-wandering)", "everyday",
                "No task. Default-mode network dominates; thoughts drift between self-relevant memories, plans and sensations.",
                Map.of(), 1.0, 60, restingDay(60),
                List.of("High DMN activity relative to PFC", "Frequent self-referential and autobiographical thoughts",
                        "Moderate thought-transition entropy", "Alpha-dominant cortical rhythm")));
        add(new Scenario("focused_task", "Focused problem solving", "everyday",
                "Working a math problem. PFC biases goal concepts; DMN is suppressed (task-negative anticorrelation).",
                Map.of(), 1.0, 60, focusedWork(60),
                List.of("High goal focus, lower thought entropy", "PFC/ACC up, DMN down",
                        "Rewarding 'solution' insights produce phasic dopamine"))) ;
        add(new Scenario("flow_state", "Flow", "everyday",
                "Challenging but tractable task with elevated dopamine and moderate noradrenaline (optimal arousal).",
                Map.of("dopamine", 1.25, "norepinephrine", 1.15), 1.0, 60, focusedWork(60),
                List.of("Highest goal focus of all scenarios", "Low rumination", "Strong working memory"))) ;
        add(new Scenario("acute_stress", "Acute stress (deadline + boss)", "stress",
                "Task under time pressure with threat cues. LC–NE and HPA axis activate; amygdala gains influence.",
                Map.of(), 1.2, 60, stressfulWork(60),
                List.of("Rising NE and cortisol", "More negative, threat-related thoughts intruding on the task",
                        "Amygdala and insula up", "Reduced goal focus vs. focused_task (Yerkes–Dodson)"))) ;
        add(new Scenario("chronic_stress", "Chronic stress", "stress",
                "Months of stress: cortisol set-point elevated, serotonin depleted, PFC weakened, amygdala sensitised.",
                Map.of("cortisol", 2.0, "serotonin", 0.7, "norepinephrine", 1.3), 1.5, 60, stressfulWork(60),
                List.of("Impaired hippocampal encoding and recall", "Reduced working-memory capacity",
                        "Higher rumination index", "Amygdala hyperactivity, PFC hypoactivity (Arnsten 2009)"))) ;
        add(new Scenario("sleep_deprivation", "24 h sleep deprivation", "sleep",
                "High adenosine (sleep pressure). Cortical gain drops, noise rises, PFC is the first casualty.",
                Map.of("adenosine", 0.95), 1.3, 60, focusedWork(60),
                List.of("Attentional lapses (blank, no-content periods)", "Reduced PFC efficacy and WM capacity",
                        "Poor memory encoding", "Emotional over-reactivity (Yoo et al. 2007)"))) ;
        add(new Scenario("caffeine_after_sleep_loss", "Sleep deprivation + caffeine", "pharmacology",
                "Caffeine antagonises adenosine receptors (modelled as lower effective adenosine) and raises NE slightly.",
                Map.of("adenosine", 0.6, "norepinephrine", 1.15), 1.3, 60, focusedWork(60),
                List.of("Partial rescue of lapses vs. sleep_deprivation", "Higher arousal; memory only partly restored"))) ;
        add(new Scenario("sleep_night", "Sleep and memory replay", "sleep",
                "Encode a day of experiences, then sleep: senses gated, hippocampus replays episodes (dream-like sequences).",
                Map.of("acetylcholine", 0.8), 1.0, 90,
                List.of(Event.cue(2, 5, "beach", 0.7), Event.cue(6, 9, "friend", 0.7), Event.cue(10, 13, "presentation", 0.7),
                        Event.cue(14, 17, "success", 0.7), Event.sleep(30, 90)),
                List.of("Replay of waking episodes during sleep", "Reduced cortical drive and sensory processing",
                        "Thought content during sleep drawn from recent memories (day-residue)"))) ;
        add(new Scenario("depression_like", "Depression-like profile", "clinical-like",
                "Low serotonin and dopamine, mildly raised cortisol: negative bias, anhedonia, sticky thoughts.",
                Map.of("serotonin", 0.45, "dopamine", 0.65, "cortisol", 1.4), 1.2, 60, restingDay(60),
                List.of("High rumination index (negative self-referential loops)", "Longer dwell time per thought",
                        "Fewer positive thoughts (anhedonia)", "DMN hyperconnectivity (Hamilton et al. 2015)"))) ;
        add(new Scenario("anxiety_like", "Anxiety-like profile", "clinical-like",
                "High tonic NE and cortisol with high threat sensitivity: hypervigilance and threat-biased thought.",
                Map.of("norepinephrine", 1.6, "cortisol", 1.5, "serotonin", 0.8), 2.0, 60, restingDay(60),
                List.of("Threat thoughts and bodily sensations (heartbeat) dominate", "High amygdala/insula activity",
                        "Elevated exploration temperature, scattered attention"))) ;
        add(new Scenario("adhd_like", "ADHD-like profile", "clinical-like",
                "Low tonic dopamine and noradrenaline in PFC: weak goal maintenance, noisy, rapidly shifting thought.",
                Map.of("dopamine", 0.6, "norepinephrine", 0.7), 1.0, 60, focusedWork(60),
                List.of("Low goal focus during a task", "High thought-transition rate and entropy",
                        "Reduced working-memory capacity"))) ;
        add(new Scenario("adhd_stimulant", "ADHD-like + stimulant", "pharmacology",
                "Methylphenidate-like action restores catecholamines toward optimum.",
                Map.of("dopamine", 1.05, "norepinephrine", 1.05), 1.0, 60, focusedWork(60),
                List.of("Goal focus restored toward focused_task levels", "Lower entropy than adhd_like"))) ;
        add(new Scenario("psychedelic_like", "Psychedelic (5-HT2A agonist)", "pharmacology",
                "5-HT2A agonism relaxes high-level priors (REBUS): flatter associations, more noise, richer dynamics.",
                Map.of("ht2aAgonism", 1.0, "norepinephrine", 1.1), 1.0, 60, restingDay(60),
                List.of("Highest thought entropy and number of distinct concepts", "Raised neural complexity (LZ)",
                        "Unusual, loosely associated transitions", "Weaker prior precision in perception"))) ;
        add(new Scenario("alcohol", "Alcohol intoxication", "pharmacology",
                "GABA-A potentiation and NMDA blockade: global inhibition up, excitation down, PFC and HPC impaired.",
                Map.of("gabaTone", 1.5, "glutamateTone", 0.8, "dopamine", 1.15), 1.0, 60, focusedWork(60),
                List.of("Fewer ignitions / slower thought", "Impaired memory encoding (blackout at high dose)",
                        "Reduced goal focus"))) ;
        add(new Scenario("meditation", "Focused-attention meditation", "everyday",
                "Attention anchored on the breath; mind-wandering is noticed and attention returned.",
                Map.of("norepinephrine", 0.9, "serotonin", 1.15, "acetylcholine", 1.1), 1.0, 60,
                List.of(Event.task(2, 60, 0.85, List.of("breath"), List.of()), Event.cue(2, 4, "breath", 0.6)),
                List.of("Reduced DMN activity and rumination", "Breath concept dominates", "Low threat, low cortisol"))) ;
        add(new Scenario("chronic_stress_rest", "Chronic stress, sitting quietly (no meditation)", "stress",
                "The control for meditation_chronic_stress: the same chronically stressed brain and the same intrusive worries, "
                        + "but sitting idle with no attentional anchor and no calming of arousal.",
                Map.of("cortisol", 2.0, "serotonin", 0.75, "norepinephrine", 1.3), 1.5, 60, stressIntrusions(false),
                List.of("Default-mode-driven worry: high rumination", "Long dwell on negative, self-relevant concepts",
                        "Elevated cortisol and amygdala activity"))) ;
        add(new Scenario("meditation_chronic_stress", "Meditation during chronic stress", "stress",
                "A chronically stressed brain (high cortisol set-point, depleted serotonin, sensitised threat system) sits down "
                        + "to meditate on the breath. Worries about deadlines, the boss and money intrude; the practice slightly "
                        + "calms arousal but one session cannot reset long-term chemistry.",
                Map.of("cortisol", 2.0, "serotonin", 0.75, "norepinephrine", 1.15, "acetylcholine", 1.1), 1.5, 60,
                stressIntrusions(true),
                List.of("Less rumination than the matched control chronic_stress_rest, but more than meditation in a healthy brain",
                        "Repeated mind-wandering to worries, with attention returning to the breath",
                        "DMN lower than in chronic_stress", "Cortisol stays elevated: one session does not reset the HPA set-point",
                        "Memory still impaired (Goyal et al. 2014: meditation's effects on stress are modest and build with practice)"))) ;
        add(new Scenario("sleep_deprivation_rest", "Sleep deprivation, sitting quietly (no meditation)", "sleep",
                "The control for meditation_sleep_deprivation: after a sleepless night (adenosine 0.95), sitting idle with "
                        + "the same sleepiness cues and worry, no attentional anchor.",
                Map.of("adenosine", 0.95), 1.3, 60, sleepySitting(false),
                List.of("Frequent lapses (no conscious content)", "Thoughts drift to tiredness and bed",
                        "Slowed (theta-range) cortical rhythm"))) ;
        add(new Scenario("meditation_sleep_deprivation", "Meditation during sleep deprivation", "sleep",
                "A novice meditates on the breath after a sleepless night. Sleep pressure lowers cortical gain and PFC control "
                        + "and adds noise; the calm, low-stimulation practice slightly lowers arousal.",
                Map.of("adenosine", 0.95, "norepinephrine", 0.9, "acetylcholine", 1.05), 1.3, 60, sleepySitting(true),
                List.of("Open question in the literature: meditation can improve vigilance after sleep loss (Kaul et al. 2010), "
                                + "but quiet, low-arousal practice also invites drowsiness and lapses",
                        "Attention on the breath well below meditation in a rested brain",
                        "Cortical rhythm stays slowed; sleep pressure (adenosine) is unchanged by meditating"))) ;
        add(new Scenario("experienced_meditator_chronic_stress", "Experienced meditator under chronic stress", "stress",
                "The same stressful life and intrusive worries, but years of practice: trained attention networks (PFC/ACC), "
                        + "meta-awareness that notices mind-wandering and returns to the breath, a less reactive amygdala and a "
                        + "modestly lower cortisol set-point.",
                Map.of("cortisol", 1.7, "serotonin", 0.85, "norepinephrine", 1.05, "acetylcholine", 1.15), 1.1, 60,
                stressIntrusions(true),
                List.of("Less rumination than the novice (meditation_chronic_stress) facing the same stress",
                        "Frequent noticing of mind-wandering followed by return to the breath (Hasenkamp et al. 2012)",
                        "Lower amygdala reactivity (Desbordes et al. 2012) and DMN activity (Brewer et al. 2011)",
                        "Cortisol lower than the novice but still above healthy baseline"),
                Map.of("attentionTraining", 2.0, "metaAwareness", 1.5))) ;
    }
}
