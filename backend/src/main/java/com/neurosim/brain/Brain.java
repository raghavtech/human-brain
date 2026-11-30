package com.neurosim.brain;

import com.neurosim.cognition.Amygdala;
import com.neurosim.cognition.ConceptWorld;
import com.neurosim.cognition.Hippocampus;
import com.neurosim.cognition.ThoughtStream;
import com.neurosim.cognition.WorkingMemory;
import com.neurosim.mass.BalloonBold;
import com.neurosim.mass.Connectome;
import com.neurosim.mass.WholeBrainModel;
import com.neurosim.math.Info;
import com.neurosim.math.Signal;
import com.neurosim.neuromod.Effects;
import com.neurosim.neuromod.NeuromodulatorSystem;
import com.neurosim.neuromod.Neuromodulators;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The integrated, multi-scale brain. One cognitive tick (10 ms):
 * <ol>
 *   <li>Environment → sensory cues, threat, task goals.</li>
 *   <li>Bias signals are assembled for every concept: senses (× ACh precision), PFC goals (× pfc efficacy),
 *       working memory, hippocampal recall, amygdala threat/negativity bias, DMN self-reference, DA reward-seeking.</li>
 *   <li>{@link ThoughtStream} evolves; an ignited concept becomes conscious content.</li>
 *   <li>Ignition events: WM gating, hippocampal encoding + cue-driven recall, amygdala appraisal, reward/RPE.</li>
 *   <li>{@link NeuromodulatorSystem} integrates threat/RPE/novelty → new {@link Effects}.</li>
 *   <li>{@link WholeBrainModel} runs 20 × 0.5 ms with region drives derived from cognition; BOLD integrates.</li>
 * </ol>
 * Causality flows both ways: thoughts change chemistry (a threatening thought raises NE/cortisol),
 * chemistry changes thoughts (cortisol impairs memory; low 5-HT makes negative thoughts sticky).
 */
public class Brain {
    private static final double DT = 0.01;           // cognitive step (s)
    private static final double MASS_DT_MS = 0.5;
    private static final int SUBSTEPS = (int) Math.round(DT * 1000 / MASS_DT_MS);
    private static final int MAX_FAST_SAMPLES = 60_000; // 60 s of 1 kHz neural-mass data for spectra

    private final Scenario scenario;
    private final long seed;
    private final ConceptWorld world;
    private final NeuromodulatorSystem nm;
    private final ThoughtStream thought;
    private final WorkingMemory wm;
    private final Hippocampus hpc;
    private final Amygdala amy;
    private final WholeBrainModel mass;
    private final BalloonBold bold;
    private final Random rng;

    /** Standing per-concept pull from the surroundings (context-dependent recall); null = none. */
    private double[] contextBias;

    /** A part of a day: from {@code start} (s) the chemistry retargets and the context pull changes. */
    public record Segment(double start, Map<String, Double> setpoints, double[] contextBias, double gapHours) {}
    private List<Segment> segments = List.of();

    /** Run several scenes back to back as one continuous mind (see PersonaSimulator.runDay). */
    public Brain withSegments(List<Segment> segs) {
        for (Segment g : segs)
            if (g.contextBias() != null && g.contextBias().length != world.size())
                throw new IllegalArgumentException("segment contextBias length must match the concept world");
        this.segments = segs;
        return this;
    }

    public Brain(Scenario scenario, Map<String, Double> overrides, long seed) {
        this(scenario, overrides, seed, null, null);
    }

    /**
     * A brain with its own concept world (e.g. a persona's people, places and memories) and an optional
     * context bias per concept, from {@link com.neurosim.persona.PersonaCompiler}.
     */
    public Brain(Scenario scenario, Map<String, Double> overrides, long seed, ConceptWorld customWorld, double[] contextBias) {
        this.scenario = scenario;
        this.seed = seed;
        Map<String, Double> sp = new HashMap<>(scenario.setpoints());
        if (overrides != null) sp.putAll(overrides);
        world = customWorld != null ? customWorld : new ConceptWorld(seed);
        if (contextBias != null && contextBias.length != world.size())
            throw new IllegalArgumentException("contextBias length must match the concept world");
        this.contextBias = contextBias;
        nm = new NeuromodulatorSystem(sp, scenario.threatSensitivity(), 1.0);
        thought = new ThoughtStream(world, seed + 1);
        wm = new WorkingMemory(seed + 2);
        hpc = new Hippocampus(world.patternDim, seed + 3);
        amy = new Amygdala();
        mass = new WholeBrainModel(MASS_DT_MS, seed + 4);
        bold = new BalloonBold(Connectome.REGIONS.size());
        rng = new Random(seed + 5);
    }

    public record ThoughtEvent(double start, double end, String concept, String category, double valence, String source) {}

    public Map<String, Object> run(double durationSec) {
        Environment env = new Environment(scenario.events());
        int steps = (int) Math.round(durationSec / DT);
        int nC = world.size(), nR = Connectome.REGIONS.size();

        // recordings
        Map<String, double[]> nmTrace = new LinkedHashMap<>();
        for (String n : Neuromodulators.NAMES) nmTrace.put(n, new double[steps]);
        nmTrace.put("phasicDopamine", new double[steps]);
        Map<String, double[]> fxTrace = new LinkedHashMap<>();
        for (String n : List.of("pfcEfficacy", "hippocampalEfficacy", "corticalGain", "negativityBias", "neuralNoise"))
            fxTrace.put(n, new double[steps]);
        double[][] regionSlow = new double[nR][steps];
        double[][] boldTrace = new double[nR][steps];
        int fastLen = Math.min(MAX_FAST_SAMPLES, steps * SUBSTEPS / 2);
        double[][] regionFast = new double[nR][fastLen];
        int fastIdx = 0;
        double[] threatTrace = new double[steps], wmLoad = new double[steps], wmCap = new double[steps];
        double[][] conceptActivity = new double[nC][steps];
        int[] contentSeq = new int[steps];

        List<ThoughtEvent> events = new ArrayList<>();
        List<int[]> encodedPairs = new ArrayList<>();
        double[] recallBias = new double[nC];
        int current = -1, previous = -1;
        double currentStart = 0, thoughtThreat = 0, valueTask = 0, rpe = 0;
        String currentSource = "spontaneous";
        int rewards = 0, replayEvents = 0;
        Set<String> sourcesThisStep = new HashSet<>();
        double sleepReplayTimer = 0;
        // trained traits (see Scenario): attention training and meta-awareness of mind-wandering
        double attentionTraining = scenario.trait("attentionTraining", 1.0);
        double metaAwareness = scenario.trait("metaAwareness", 0.0);
        double returnImpulse = 0;      // ACC → PFC "return to the anchor" signal after noticing
        double offAnchorSince = -1;    // start of the current mind-wandering episode (−1 = on the anchor / no task)
        int noticings = 0;
        // context pull habituates: a memory just recalled loses part of its pull and recovers over ~20 s
        double[] ctx = contextBias == null ? null : contextBias.clone();

        int segIdx = -1;
        for (int s = 0; s < steps; s++) {
            double t = s * DT;
            // day segments: retarget chemistry and swap the context pull at each boundary
            while (segIdx + 1 < segments.size() && t >= segments.get(segIdx + 1).start()) {
                Segment g = segments.get(++segIdx);
                if (segIdx > 0) nm.retarget(g.setpoints(), g.gapHours());
                contextBias = g.contextBias();
                ctx = contextBias == null ? null : contextBias.clone();
            }
            Environment.Snapshot snap = env.at(t, DT);
            Effects fx = nm.effects();
            Neuromodulators st = nm.state();

            // ---- 1. assemble biases for every concept -------------------------------------
            double[] in = new double[nC];
            sourcesThisStep.clear();
            double cueTotal = 0;
            double sensoryGate = snap.awake() ? 1.0 : 0.15;   // thalamic gating during sleep
            for (Environment.Event cue : snap.cues()) {
                if (!world.has(cue.concept())) continue;
                in[world.id(cue.concept())] += 0.55 * cue.value() * Math.min(1.6, fx.sensoryPrecision()) * sensoryGate;
                cueTotal += cue.value() * sensoryGate;
            }
            // PFC top-down goal bias; supralinear in efficacy (recurrent PFC attractor needs enough D1/α2A tone)
            double goalBias = 0.4 * snap.taskDemand() * Math.pow(fx.pfcEfficacy(), 1.5) * attentionTraining;
            for (String g : snap.goals()) if (world.has(g)) in[world.id(g)] += goalBias + returnImpulse;
            returnImpulse *= Math.exp(-DT / 1.0);
            for (WorkingMemory.Item it : wm.items()) in[it.concept] += 0.12 * it.strength * fx.pfcEfficacy();
            double dmnDrive = snap.awake() ? (1 - snap.taskDemand() * fx.pfcEfficacy()) : 0.3;
            for (int k = 0; k < nC; k++) {
                ConceptWorld.Concept c = world.get(k);
                in[k] += recallBias[k];
                if (ctx != null) {
                    if (snap.awake()) in[k] += ctx[k];
                    ctx[k] += (contextBias[k] - ctx[k]) * DT / 20.0;
                }
                in[k] += 0.3 * Math.max(0, fx.negativityBias()) * Math.max(0, -c.valence());
                in[k] += 0.25 * amy.response(c.name(), fx);
                in[k] += 0.04 * Math.max(0, st.norepinephrine - 1) * Math.abs(c.valence());
                in[k] += 0.15 * dmnDrive * c.selfRelevance();
                in[k] += 0.08 * st.dopamine * Math.max(0, c.valence());
                recallBias[k] *= Math.exp(-DT / 1.0);
            }

            // ---- sleep: hippocampal replay injects stored episodes ("dreaming") ---------------
            if (!snap.awake()) {
                sleepReplayTimer -= DT;
                if (sleepReplayTimer <= 0 && hpc.episodeCount() > 0) {
                    boolean[] ep = hpc.replay(1).get(0);
                    for (int k = 0; k < nC; k++)
                        if (Hippocampus.overlap(world.patterns[k], ep) > 0.8) recallBias[k] += 0.5;
                    replayEvents++;
                    sleepReplayTimer = 1.5 + rng.nextDouble();
                }
            }

            // ---- 2. thought dynamics ------------------------------------------------------
            int content = thought.step(DT, in, fx);
            contentSeq[s] = content;
            double[] act = thought.activity();
            for (int k = 0; k < nC; k++) conceptActivity[k][s] = act[k];

            rpe = 0;
            boolean encodingEvent = false;
            if (content != current) {
                if (current >= 0) {
                    ConceptWorld.Concept c = world.get(current);
                    events.add(new ThoughtEvent(currentStart, t, c.name(), c.category(), c.valence(), currentSource));
                }
                if (content >= 0) {
                    ConceptWorld.Concept c = world.get(content);
                    currentSource = classifySource(content, snap, recallBias, fx);
                    if (ctx != null) ctx[content] *= 0.5;   // repetition suppression
                    // working memory gating
                    boolean goal = snap.goals().contains(c.name());
                    wm.offer(content, goal ? 0.8 : 0.1, c.valence(), fx, st.phasicDopamine);
                    // hippocampus: encode (previous → current) episode, recall associates of the current thought
                    if (previous >= 0 && previous != content && snap.awake()) {
                        boolean[] ep = or(world.patterns[previous], world.patterns[content]);
                        if (hpc.encode(ep, fx.hippocampalEfficacy())) { encodedPairs.add(new int[]{previous, content}); encodingEvent = true; }
                    }
                    if (hpc.episodeCount() > 0) {
                        boolean[] rec = hpc.recall(world.patterns[content], fx.hippocampalEfficacy(), activeCount(world.patterns[content]) * 2);
                        for (int k = 0; k < nC; k++)
                            if (k != content && Hippocampus.overlap(world.patterns[k], rec) > 0.6)
                                recallBias[k] += 0.3 * fx.hippocampalEfficacy();
                    }
                    // amygdala appraisal of what we are now thinking about
                    thoughtThreat = Math.max(thoughtThreat, amy.appraise(c, fx));
                    // reward: reaching a goal state during a task (insight)
                    if (snap.rewardConcepts().contains(c.name())) {
                        rpe = 1 - valueTask;
                        valueTask += 0.3 * rpe;
                        rewards++;
                    }
                    previous = content;
                }
                current = content;
                currentStart = t;
            }
            // ---- meta-awareness (ACC monitoring): notice off-task thought, let go, return to the anchor ----
            // The monitor tracks the mind-wandering *episode* (time away from the goal across a chain of thoughts),
            // not the age of a single thought (Hasenkamp et al. 2012: wander → notice → shift → sustain).
            boolean noticedNow = false;
            boolean onAnchor = current >= 0 && snap.goals().contains(world.get(current).name());
            if (!snap.awake() || snap.taskDemand() <= 0 || onAnchor) offAnchorSince = -1;
            else if (offAnchorSince < 0) offAnchorSince = t;
            if (metaAwareness > 0 && offAnchorSince >= 0 && t - offAnchorSince > 4.0 / metaAwareness) {
                if (current >= 0) thought.release(current, 0.8);
                returnImpulse = 0.35;
                offAnchorSince = t;          // a new episode starts if attention does not come back
                noticedNow = true;
                noticings++;
            }
            thoughtThreat *= Math.exp(-DT / 2.0);

            // ---- 3. chemistry ---------------------------------------------------------------
            double threat = snap.threat() + 0.5 * thoughtThreat;
            double novelty = snap.cueOnset() ? 20 : 0;        // brief LC/basal-forebrain orienting pulse
            if (!snap.awake()) { threat *= 0.3; novelty = 0; }
            fx = nm.step(DT, rpe / DT * 0.05, threat, novelty, snap.awake());
            wm.decay(DT, fx);
            st = nm.state();

            // ---- 4. whole-brain neural mass ---------------------------------------------------
            double[] drive = new double[nR];
            double conscious = content >= 0 ? 1 : 0;
            double recallAct = Arrays.stream(recallBias).sum();
            put(drive, "THAL", 0.6 * cueTotal);
            put(drive, "SENS", 0.8 * cueTotal);
            put(drive, "ASSOC", 0.4 * conscious);
            put(drive, "PFC", 0.7 * snap.taskDemand() + 0.08 * wm.items().size());
            put(drive, "ACC", 0.4 * snap.taskDemand() + 0.2 * threat + (noticedNow ? 1.5 : 0));
            put(drive, "INS", 0.3 * threat + (content >= 0 && world.get(content).category().equals("body") ? 0.4 : 0));
            put(drive, "DMN", 0.7 * dmnDrive);
            put(drive, "MOT", 0.2 * snap.taskDemand());
            put(drive, "HPC", 0.4 * Math.min(1, recallAct) + (encodingEvent ? 2.0 : 0));
            put(drive, "AMY", 0.8 * threat);
            put(drive, "HYP", 0.4 * threat);
            put(drive, "STR", 2.0 * Math.max(0, st.phasicDopamine) + 0.2 * st.dopamine);
            put(drive, "OFC", 1.0 * Math.max(0, st.phasicDopamine) + 0.2 * st.dopamine);
            if (!snap.awake()) for (int r = 0; r < nR; r++) drive[r] -= 0.6;
            double[] gain = WholeBrainModel.regionalGain(fx, st);
            double[] meanE = new double[nR];
            for (int sub = 0; sub < SUBSTEPS; sub++) {
                double[] e = mass.step(drive, gain, fx.inhibition(), fx.neuralNoise());
                for (int r = 0; r < nR; r++) meanE[r] += e[r] / SUBSTEPS;
                if (sub % 2 == 0 && fastIdx < fastLen) { for (int r = 0; r < nR; r++) regionFast[r][fastIdx] = e[r]; fastIdx++; }
            }
            double[] y = bold.step(meanE, DT);
            for (int r = 0; r < nR; r++) { regionSlow[r][s] = meanE[r]; boldTrace[r][s] = y[r]; }

            // ---- recordings -------------------------------------------------------------------
            for (String n : Neuromodulators.NAMES) nmTrace.get(n)[s] = st.get(n);
            nmTrace.get("phasicDopamine")[s] = st.phasicDopamine;
            fxTrace.get("pfcEfficacy")[s] = fx.pfcEfficacy();
            fxTrace.get("hippocampalEfficacy")[s] = fx.hippocampalEfficacy();
            fxTrace.get("corticalGain")[s] = fx.corticalGain();
            fxTrace.get("negativityBias")[s] = fx.negativityBias();
            fxTrace.get("neuralNoise")[s] = fx.neuralNoise();
            threatTrace[s] = threat;
            wmLoad[s] = wm.items().size();
            wmCap[s] = wm.capacity(fx);
        }
        if (current >= 0) {
            ConceptWorld.Concept c = world.get(current);
            events.add(new ThoughtEvent(currentStart, durationSec, c.name(), c.category(), c.valence(), currentSource));
        }

        return assemble(durationSec, steps, env, nmTrace, fxTrace, regionSlow, regionFast, fastIdx, boldTrace,
                threatTrace, wmLoad, wmCap, conceptActivity, contentSeq, events, encodedPairs, rewards, replayEvents, noticings);
    }

    private String classifySource(int k, Environment.Snapshot snap, double[] recallBias, Effects fx) {
        String name = world.get(k).name();
        for (Environment.Event c : snap.cues()) if (name.equals(c.concept())) return "sensory";
        if (snap.goals().contains(name)) return "goal-directed";
        if (!snap.awake()) return recallBias[k] > 0.1 ? "replay" : "dream";
        if (recallBias[k] > 0.1) return "memory";
        if (contextBias != null && contextBias[k] > 0.05) return "context";
        if (amy.appraise(world.get(k), fx) > 0.4) return "emotional";
        return "associative";
    }

    private Map<String, Object> assemble(double dur, int steps, Environment env, Map<String, double[]> nmTrace,
                                         Map<String, double[]> fxTrace, double[][] regionSlow, double[][] regionFast,
                                         int fastLen, double[][] boldTrace, double[] threatTrace, double[] wmLoad,
                                         double[] wmCap, double[][] conceptActivity, int[] contentSeq,
                                         List<ThoughtEvent> events, List<int[]> encodedPairs, int rewards, int replays, int noticings) {
        int nR = Connectome.REGIONS.size(), pts = Math.min(steps, 600);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scenario", scenario);
        out.put("seed", seed);
        out.put("durationSec", dur);
        double[] time = new double[pts];
        for (int i = 0; i < pts; i++) time[i] = (i + 0.5) * dur / pts;
        out.put("time", time);

        Map<String, double[]> nmDs = new LinkedHashMap<>();
        nmTrace.forEach((k, v) -> nmDs.put(k, Signal.downsample(v, pts)));
        out.put("neuromodulators", nmDs);
        Map<String, double[]> fxDs = new LinkedHashMap<>();
        fxTrace.forEach((k, v) -> fxDs.put(k, Signal.downsample(v, pts)));
        out.put("effects", fxDs);

        Map<String, double[]> regions = new LinkedHashMap<>(), boldMap = new LinkedHashMap<>();
        Map<String, Map<String, Double>> bands = new LinkedHashMap<>();
        Map<String, Double> peak = new LinkedHashMap<>(), meanAct = new LinkedHashMap<>();
        double[][] fastTrim = new double[nR][];
        for (int r = 0; r < nR; r++) {
            String id = Connectome.REGIONS.get(r).id();
            regions.put(id, Signal.downsample(regionSlow[r], pts));
            boldMap.put(id, Signal.downsample(boldTrace[r], pts));
            fastTrim[r] = Arrays.copyOfRange(regionFast[r], Math.min(fastLen, 500), fastLen);
            double[] bp = Signal.relativeBandPowers(fastTrim[r], 1000);
            Map<String, Double> bm = new LinkedHashMap<>();
            for (int b = 0; b < bp.length; b++) bm.put(Signal.BANDS[b], bp[b]);
            bands.put(id, bm);
            peak.put(id, Signal.peakFrequency(fastTrim[r], 1000, 1));
            meanAct.put(id, Signal.mean(regionSlow[r]));
        }
        out.put("regions", regions);
        out.put("bold", boldMap);
        out.put("bandPower", bands);
        out.put("peakFrequencyHz", peak);
        out.put("meanRegionActivity", meanAct);
        out.put("functionalConnectivity", Signal.correlationMatrix(regionSlow));
        out.put("regionIds", Connectome.REGIONS.stream().map(Connectome.Region::id).toList());

        Map<String, double[]> concepts = new LinkedHashMap<>();
        for (int k = 0; k < world.size(); k++) concepts.put(world.get(k).name(), Signal.downsample(conceptActivity[k], pts));
        out.put("conceptActivity", concepts);
        out.put("thoughts", events);
        out.put("threat", Signal.downsample(threatTrace, pts));
        out.put("workingMemoryLoad", Signal.downsample(wmLoad, pts));
        out.put("workingMemoryCapacity", Signal.downsample(wmCap, pts));
        out.put("finalWorkingMemory", wm.items().stream().map(i -> world.get(i.concept).name()).toList());

        // ---------- metrics -----------------------------------------------------------------
        Map<String, Object> m = new LinkedHashMap<>();
        List<String> seq = events.stream().map(ThoughtEvent::concept).toList();
        double minutes = dur / 60.0;
        m.put("thoughtsPerMinute", events.size() / minutes);
        m.put("distinctThoughts", (double) new HashSet<>(seq).size());
        m.put("meanDwellSec", events.stream().mapToDouble(e -> e.end() - e.start()).average().orElse(0));
        m.put("transitionEntropyBits", Info.transitionEntropy(seq));
        int blank = 0, neg = 0, pos = 0, goalSteps = 0, taskSteps = 0;
        double selfRel = 0;
        int conscious = 0;
        for (int s = 0; s < steps; s++) {
            int c = contentSeq[s];
            Environment.Snapshot snap = env.at(s * DT, DT);
            if (snap.taskDemand() > 0) { taskSteps++; if (c >= 0 && snap.goals().contains(world.get(c).name())) goalSteps++; }
            if (c < 0) { blank++; continue; }
            conscious++;
            double v = world.get(c).valence();
            if (v < -0.3) neg++;
            if (v > 0.3) pos++;
            selfRel += world.get(c).selfRelevance();
        }
        m.put("ruminationIndex", (double) neg / steps);
        m.put("positiveFraction", (double) pos / steps);
        m.put("blankFraction", (double) blank / steps);
        m.put("goalFocus", taskSteps == 0 ? null : (double) goalSteps / taskSteps);
        m.put("selfFocus", conscious == 0 ? 0 : selfRel / conscious);
        m.put("meanWorkingMemoryLoad", Signal.mean(wmLoad));
        m.put("meanWorkingMemoryCapacity", Signal.mean(wmCap));
        m.put("episodesEncoded", (double) encodedPairs.size());
        m.put("experienceRecall", recallAccuracy(encodedPairs));
        m.put("memoryProbeAccuracy", memoryProbe(Signal.mean(fxTrace.get("hippocampalEfficacy"))));
        m.put("insightRewards", (double) rewards);
        m.put("sleepReplays", (double) replays);
        m.put("mindWanderingCaughtPerMin", noticings / minutes);
        m.put("meanThreat", Signal.mean(threatTrace));
        for (String k : List.of("dopamine", "serotonin", "norepinephrine", "cortisol", "adenosine"))
            m.put("mean_" + k, Signal.mean(nmTrace.get(k)));
        m.put("meanPfcEfficacy", Signal.mean(fxTrace.get("pfcEfficacy")));
        m.put("meanHippocampalEfficacy", Signal.mean(fxTrace.get("hippocampalEfficacy")));
        int dmn = Connectome.index("DMN"), pfc = Connectome.index("PFC"), amyI = Connectome.index("AMY");
        m.put("dmnMinusPfc", Signal.mean(regionSlow[dmn]) - Signal.mean(regionSlow[pfc]));
        m.put("amygdalaActivity", Signal.mean(regionSlow[amyI]));
        m.put("globalSynchrony", Signal.kuramoto(Arrays.stream(fastTrim).map(x -> Arrays.copyOf(x, Math.min(x.length, 8192))).toArray(double[][]::new)));
        double[] cortex = new double[fastTrim[0].length];
        for (String id : List.of("SENS", "ASSOC", "PFC", "DMN")) {
            double[] x = fastTrim[Connectome.index(id)];
            for (int i = 0; i < cortex.length; i++) cortex[i] += x[i];
        }
        m.put("neuralComplexityLZ", Info.lempelZivOfSignal(Arrays.copyOf(cortex, Math.min(cortex.length, 20000))));
        m.put("dominantCorticalFrequencyHz", Signal.peakFrequency(cortex, 1000, 1));
        out.put("metrics", m);
        return out;
    }

    /** Memory test: cue with the first concept of each stored episode; is the partner reconstructed? */
    private double recallAccuracy(List<int[]> pairs) {
        if (pairs.isEmpty()) return 0;
        int ok = 0, n = Math.min(pairs.size(), 40);
        double eff = nm.effects().hippocampalEfficacy();
        for (int i = pairs.size() - n; i < pairs.size(); i++) {
            int[] p = pairs.get(i);
            boolean[] rec = hpc.recall(world.patterns[p[0]], eff, activeCount(world.patterns[p[0]]) * 2);
            if (Hippocampus.overlap(world.patterns[p[1]], rec) > 0.6) ok++;
        }
        return (double) ok / n;
    }

    /**
     * Controlled memory probe: a fresh hippocampus encodes 12 novel paired associates (each concept used once)
     * at this brain's mean hippocampal efficacy, then is tested by cued recall. Isolates the chemistry effect.
     */
    private double memoryProbe(double efficacy) {
        Hippocampus probe = new Hippocampus(world.patternDim, seed + 99);
        List<Integer> ids = new ArrayList<>();
        for (int k = 0; k < world.size(); k++) ids.add(k);
        java.util.Collections.shuffle(ids, new Random(seed + 98));
        List<int[]> pairs = new ArrayList<>();
        for (int i = 0; i + 1 < 24; i += 2) {
            int a = ids.get(i), b = ids.get(i + 1);
            if (probe.encode(or(world.patterns[a], world.patterns[b]), efficacy)) pairs.add(new int[]{a, b});
        }
        int ok = 0;
        for (int[] p : pairs) {
            boolean[] rec = probe.recall(world.patterns[p[0]], efficacy, activeCount(world.patterns[p[0]]) * 2);
            if (Hippocampus.overlap(world.patterns[p[1]], rec) > 0.6) ok++;
        }
        return ok / 12.0;   // unencoded items count as forgotten
    }

    private static void put(double[] drive, String id, double v) { drive[Connectome.index(id)] += v; }

    private static boolean[] or(boolean[] a, boolean[] b) {
        boolean[] c = new boolean[a.length];
        for (int i = 0; i < a.length; i++) c[i] = a[i] || b[i];
        return c;
    }

    private static int activeCount(boolean[] a) { int c = 0; for (boolean b : a) if (b) c++; return c; }
}
