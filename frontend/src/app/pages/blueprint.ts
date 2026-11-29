import { Component } from '@angular/core';

@Component({
  selector: 'page-blueprint',
  template: `
  <div class="panel prose">
    <h2>Blueprint: how this emulator maps onto the brain</h2>
    <p>Real whole-brain emulation (86 billion neurons, ~10<sup>14–15</sup> synapses) is far beyond current data and compute.
      NeuroSim instead links <b>three levels of description</b>, each a well-established model family, so that a change at one level
      (a molecule) propagates to the others (rhythms, memories, thoughts). It is a hypothesis-testing instrument, not a replica of a person.</p>

    <svg viewBox="0 0 900 300" class="diagram" role="img" aria-label="Three-level architecture">
      <defs><marker id="ar" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse"><path d="M0,0 L10,5 L0,10 z" fill="currentColor" /></marker></defs>
      <g class="box l3"><rect x="20" y="16" width="620" height="78" rx="10" /><text x="36" y="40" class="t">Level 3 · Cognitive architecture (10 ms ticks)</text>
        <text x="36" y="62">thought stream (latching attractors + global-workspace ignition) · working memory (DA-gated, ~4 slots)</text>
        <text x="36" y="80">hippocampus (DG separation · CA3 completion) · amygdala (fear + vmPFC extinction) · basal ganglia (OpAL) · predictive coding</text></g>
      <g class="box l2"><rect x="20" y="114" width="620" height="70" rx="10" /><text x="36" y="138" class="t">Level 2 · Whole-brain neural mass (0.5 ms)</text>
        <text x="36" y="160">15 Wilson–Cowan E/I regions · connectome with conduction delays · Balloon–Windkessel BOLD</text>
        <text x="36" y="176">→ oscillations (alpha/beta/theta), functional connectivity, simulated fMRI</text></g>
      <g class="box l1"><rect x="20" y="204" width="620" height="70" rx="10" /><text x="36" y="228" class="t">Level 1 · Spiking microcircuit (1 ms)</text>
        <text x="36" y="250">Izhikevich pyramidal (RS) + PV interneurons (FS) · AMPA / GABA-A kinetics · STDP &amp; three-factor learning</text>
        <text x="36" y="266">→ spike rasters, firing statistics, PING gamma</text></g>
      <g class="box nm"><rect x="680" y="16" width="200" height="258" rx="10" /><text x="696" y="40" class="t">Neuromodulators</text>
        <text x="696" y="64">DA · 5-HT · NE · ACh</text><text x="696" y="84">cortisol · adenosine</text><text x="696" y="104">GABA / glutamate tone</text><text x="696" y="124">5-HT2A agonism</text>
        <text x="696" y="160" class="s">set gain, noise, plasticity,</text><text x="696" y="176" class="s">precision, PFC / HPC efficacy,</text><text x="696" y="192" class="s">negativity bias, adaptation</text>
        <text x="696" y="228" class="s">driven back by threat, RPE,</text><text x="696" y="244" class="s">novelty and sleep</text></g>
      <line x1="678" y1="55" x2="644" y2="55" class="arr" marker-end="url(#ar)" /><line x1="678" y1="150" x2="644" y2="150" class="arr" marker-end="url(#ar)" />
      <line x1="678" y1="240" x2="644" y2="240" class="arr" marker-end="url(#ar)" />
      <line x1="330" y1="96" x2="330" y2="112" class="arr" marker-end="url(#ar)" marker-start="url(#ar)" />
    </svg>

    <h3>How a thought forms (the core loop)</h3>
    <ol>
      <li><b>Bias assembly.</b> Every concept assembly receives input from the senses (× ACh precision), PFC goals (× PFC efficacy<sup>1.5</sup>), working memory, hippocampal recall, amygdala threat and negativity bias (low 5-HT), default-mode self-relevance, and dopamine reward-seeking.</li>
      <li><b>Competition.</b> <code>τ<sub>m</sub> ṁ<sub>k</sub> = −m<sub>k</sub> + σ(β[g(w<sub>s</sub>m<sub>k</sub> + w<sub>a</sub>Σ A<sub>kj</sub>m<sub>j</sub>) − w<sub>i</sub>·max<sub>j≠k</sub>m<sub>j</sub> − θ<sub>k</sub> + b + I<sub>k</sub> − x<sub>0</sub>]) + ξ</code>. Lateral inhibition lets one assembly win.</li>
      <li><b>Ignition.</b> Above 0.7 the winner becomes conscious content (Global Neuronal Workspace) and is broadcast: gated into working memory, encoded by the hippocampus with the previous thought, used as a recall cue, appraised by the amygdala, and checked for reward (RPE → dopamine).</li>
      <li><b>Fatigue and handoff.</b> <code>τ<sub>a</sub> θ̇<sub>k</sub> = −θ<sub>k</sub> + α·adapt·m<sub>k</sub></code>. As the winner tires (~1 s), the most associated or most strongly biased assembly takes over: latching dynamics, i.e. a stream of thought.</li>
      <li><b>Chemistry closes the loop.</b> A threatening thought raises NE and cortisol, which lowers PFC and hippocampal efficacy, which changes which thoughts win next.</li>
    </ol>

    <h3>Brain structure → software component</h3>
    <table>
      <thead><tr><th>Brain</th><th>Function</th><th>Software</th><th>Mathematics</th></tr></thead>
      <tbody>
        <tr><td>Cortical neurons</td><td>Spiking computation</td><td><code>IzhikevichPopulation</code>, <code>LifPopulation</code></td><td>v̇ = 0.04v² + 5v + 140 − u + I</td></tr>
        <tr><td>Synapses</td><td>Transmission, learning</td><td><code>Projection</code></td><td>Exponential kinetics, STDP traces, DA eligibility</td></tr>
        <tr><td>Cortical column</td><td>Rhythms, E/I balance</td><td><code>CorticalColumn</code></td><td>PING gamma, Welch PSD</td></tr>
        <tr><td>Brain regions + white matter</td><td>Large-scale dynamics</td><td><code>WholeBrainModel</code>, <code>Connectome</code></td><td>Wilson–Cowan with delays</td></tr>
        <tr><td>Neurovascular coupling</td><td>fMRI signal</td><td><code>BalloonBold</code></td><td>Balloon–Windkessel ODEs</td></tr>
        <tr><td>VTA, raphe, LC, basal forebrain, HPA</td><td>Neuromodulation</td><td><code>NeuromodulatorSystem</code>, <code>Effects</code></td><td>First-order kinetics, inverted-U</td></tr>
        <tr><td>Association cortex</td><td>Concepts, semantic memory</td><td><code>ConceptWorld</code></td><td>Weighted association graph, sparse codes</td></tr>
        <tr><td>Fronto-parietal workspace</td><td>Conscious access</td><td><code>ThoughtStream</code></td><td>Latching attractors, ignition threshold</td></tr>
        <tr><td>Dorsolateral PFC</td><td>Working memory</td><td><code>WorkingMemory</code></td><td>Capacity 1 + 3·pfc, DA-gated (PBWM)</td></tr>
        <tr><td>Hippocampus</td><td>Episodic memory</td><td><code>Hippocampus</code></td><td>k-WTA expansion, covariance Hopfield</td></tr>
        <tr><td>Amygdala + vmPFC</td><td>Fear, extinction</td><td><code>Amygdala</code></td><td>Rescorla–Wagner, inhibitory extinction</td></tr>
        <tr><td>Basal ganglia</td><td>Action selection</td><td><code>BasalGanglia</code></td><td>OpAL actor–critic, softmax</td></tr>
        <tr><td>Parietal accumulators</td><td>Decisions</td><td><code>DriftDiffusion</code></td><td>dx = v dt + σ dW, closed forms</td></tr>
        <tr><td>Sensory hierarchy</td><td>Perception</td><td><code>PredictiveCoder</code></td><td>Free-energy gradient descent</td></tr>
        <tr><td>Hippocampal retrieval as RAG</td><td>Explaining results</td><td><code>HybridRetriever</code>, <code>NeuroAdvisor</code></td><td>BM25 + hashed TF-IDF + nomic embeddings, RRF, MMR; local LLM (Ollama) or Claude</td></tr>
      </tbody>
    </table>

    <h3>Honest limits</h3>
    <ul>
      <li>Connectome weights are qualitative; parameters are hand-tuned to reproduce <i>qualitative</i> findings (tested in <code>BrainFindingsTest</code>).</li>
      <li>The concept vocabulary is small and hand-built; real semantic memory is vastly larger and learned.</li>
      <li>Clinical-like profiles are caricatures for exploring mechanisms, not diagnostic tools or medical advice.</li>
    </ul>
    <p class="muted">The full written blueprint, including the roadmap toward data-driven emulation, is in <code>BLUEPRINT.md</code> at the repository root.</p>
  </div>`,
  styles: [`
    .prose { max-width: 1100px; font-size: 14px; line-height: 1.55; }
    .diagram { width: 100%; max-width: 900px; display: block; margin: 12px 0 20px; color: var(--muted); }
    .box rect { stroke-width: 1.2; } .box text { font-size: 12px; fill: var(--text); } .box .t { font-weight: 700; font-size: 13px; } .box .s { fill: var(--muted); }
    .l3 rect { fill: rgba(78,121,167,.12); stroke: #4e79a7; } .l2 rect { fill: rgba(89,161,79,.12); stroke: #59a14f; }
    .l1 rect { fill: rgba(242,142,43,.12); stroke: #f28e2b; } .nm rect { fill: rgba(176,122,161,.12); stroke: #b07aa1; }
    .arr { stroke: currentColor; stroke-width: 1.4; }
    table { border-collapse: collapse; width: 100%; font-size: 13px; }
    th, td { text-align: left; padding: 5px 8px; border-bottom: 1px solid var(--grid); vertical-align: top; }
    code { background: var(--surface-2); padding: 1px 5px; border-radius: 4px; font-size: 12px; }
  `],
})
export class BlueprintPage {}
