import { Component, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { Subject, debounceTime, switchMap } from 'rxjs';
import { Api, Connectome, Effects, Scenario, SimulationResult } from '../core/api';
import { AppState, METRICS, NEUROMODULATORS, PALETTE, fmtMetric } from '../core/state';
import { LineChart, Series } from '../charts/line-chart';
import { BrainMap } from '../charts/brain-map';
import { ThoughtTimeline } from '../charts/thought-timeline';
import { HeatMap } from '../charts/heatmap';

@Component({
  selector: 'page-simulate',
  imports: [LineChart, BrainMap, ThoughtTimeline, HeatMap, DecimalPipe],
  template: `
  <div class="layout">
    <aside class="panel controls">
      <h3>1 · Situation</h3>
      <select [value]="scenarioId()" (change)="pickScenario($any($event.target).value)">
        @for (g of groups(); track g.cat) {
          <optgroup [label]="g.cat">
            @for (s of g.items; track s.id) { <option [value]="s.id" [selected]="s.id === scenarioId()">{{ s.name }}</option> }
          </optgroup>
        }
      </select>
      @if (scenario(); as s) {
        <p class="desc">{{ s.description }}</p>
        @if (traitList().length) {
          <div class="traits">Trained traits: @for (t of traitList(); track t.k) { <span class="pill" [title]="t.hint">{{ t.label }} {{ t.v }}</span> }</div>
        }
        <details><summary>Literature predicts</summary><ul>@for (e of s.expectations; track e) { <li>{{ e }}</li> }</ul></details>
      }
      <div class="row">
        <label>Duration <input type="number" min="10" max="300" [value]="duration()" (change)="duration.set(+$any($event.target).value)" /> s</label>
        <label>Seed <input type="number" [value]="seed()" (change)="seed.set(+$any($event.target).value)" /></label>
      </div>

      <h3>2 · Brain chemistry <button class="link" (click)="resetChem()">reset</button></h3>
      @for (n of nms; track n.key) {
        <div class="slider" [title]="n.hint">
          <div class="sl-head"><span>{{ n.label }}</span><b [class.changed]="isChanged(n.key)">{{ levels()[n.key] | number: '1.2-2' }}</b></div>
          <input type="range" [min]="n.min" [max]="n.max" [step]="n.step" [value]="levels()[n.key]" (input)="setLevel(n.key, +$any($event.target).value)" />
        </div>
      }
      @if (effects(); as fx) {
        <div class="fx">
          <div class="fx-title">Predicted functional effects</div>
          @for (f of fxRows; track f.key) {
            <div class="fx-row"><span>{{ f.label }}</span>
              <div class="bar"><div class="fill" [style.width.%]="barPct(fx[f.key], f.max)" [class.low]="fx[f.key] < f.ref * 0.75" [class.high]="fx[f.key] > f.ref * 1.25"></div>
                <div class="ref" [style.left.%]="barPct(f.ref, f.max)"></div></div>
              <b>{{ fx[f.key] | number: '1.2-2' }}</b></div>
          }
        </div>
      }
      <button class="primary run" (click)="run()" [disabled]="loading()">{{ loading() ? 'Simulating…' : '▶ Run simulation' }}</button>
      @if (error()) { <div class="error">{{ error() }}</div> }
    </aside>

    <section class="results">
      @if (!result() && !loading()) {
        <div class="panel empty">
          <h2>Emulate a brain in a situation</h2>
          <p>Choose a situation and adjust neuromodulators, then run. The brain runs at three linked levels:
            a <b>cognitive layer</b> where thoughts form as competing attractors that ignite into a global workspace,
            a <b>15-region neural-mass model</b> producing rhythms and simulated fMRI, and a <b>neuromodulator system</b>
            whose chemistry is changed by what the brain thinks, and in turn changes how it thinks.</p>
        </div>
      }
      @if (loading()) { <div class="panel empty"><div class="spinner"></div> Integrating ~{{ duration() * 2000 | number }} neural-mass steps…</div> }
      @if (result(); as r) {
        <div class="panel">
          <div class="head-row">
            <h2>{{ r.scenario.name }}</h2>
            <button (click)="askAi()">Ask the AI neuroscientist about this run →</button>
          </div>
          <div class="metrics">
            @for (m of metricCards(); track m.key) {
              <div class="metric" [title]="m.hint"><div class="m-label">{{ m.label }}</div><div class="m-val">{{ m.value }}</div></div>
            }
          </div>
        </div>
        <div class="panel">
          <h3>Stream of consciousness</h3>
          <thought-timeline [thoughts]="r.thoughts" [events]="r.scenario.events" [duration]="r.durationSec" />
          <div class="wm">Working memory at end: @for (w of r.finalWorkingMemory; track w) { <span class="pill">{{ w }}</span> } @empty { <i>empty</i> }</div>
        </div>
        <div class="grid2">
          <div class="panel">
            <h3>Whole-brain activity</h3>
            @if (connectome(); as c) { <brain-map [connectome]="c" [activity]="r.regions" [time]="r.time" /> }
          </div>
          <div class="panel">
            <h3>Neuromodulators</h3>
            <line-chart [series]="nmSeries()" [x]="r.time" [height]="200" [spans]="spans()" />
            <h3 class="mt">Functional state</h3>
            <line-chart [series]="fxSeries()" [x]="r.time" [height]="160" />
          </div>
        </div>
        <div class="grid2">
          <div class="panel">
            <h3>Concept assemblies (top 6 by activity)</h3>
            <line-chart [series]="conceptSeries()" [x]="r.time" [height]="190" [yMin]="0" [yMax]="1" />
            <h3 class="mt">Region activity</h3>
            <line-chart [series]="regionSeries()" [x]="r.time" [height]="180" />
          </div>
          <div class="panel">
            <h3>Simulated fMRI BOLD (%)</h3>
            <line-chart [series]="boldSeries()" [x]="r.time" [height]="160" />
            <h3 class="mt">Functional connectivity</h3>
            <heat-map [matrix]="r.functionalConnectivity" [labels]="r.regionIds" />
          </div>
        </div>
        <div class="panel">
          <h3>Rhythms: relative band power per region</h3>
          <table class="bands">
            <thead><tr><th>Region</th>@for (b of bandNames; track b) { <th>{{ b }}</th> }<th>Peak</th></tr></thead>
            <tbody>
              @for (id of r.regionIds; track id) {
                <tr><td>{{ id }}</td>
                  @for (b of bandNames; track b) {
                    <td><div class="cellbar" [style.width.%]="r.bandPower[id][b] * 100"></div><span>{{ r.bandPower[id][b] * 100 | number: '1.0-0' }}%</span></td>
                  }
                  <td>{{ r.peakFrequencyHz[id] | number: '1.1-1' }} Hz</td></tr>
              }
            </tbody>
          </table>
        </div>
      }
    </section>
  </div>`,
  styles: [`
    .layout { display: grid; grid-template-columns: 320px 1fr; gap: 16px; align-items: start; }
    @media (max-width: 1000px) { .layout { grid-template-columns: 1fr; } }
    .controls { position: sticky; top: 12px; max-height: calc(100vh - 90px); overflow: auto; }
    .controls select, .controls input[type=number] { width: 100%; }
    .row { display: flex; gap: 8px; margin: 8px 0; } .row label { flex: 1; font-size: 12px; color: var(--muted); } .row input { width: 70px !important; }
    .desc { font-size: 13px; color: var(--muted); margin: 8px 0; }
    .traits { font-size: 12px; color: var(--muted); margin-bottom: 8px; }
    details { font-size: 12px; color: var(--muted); } details ul { padding-left: 18px; margin: 4px 0; }
    h3 { display: flex; justify-content: space-between; align-items: center; }
    .slider { margin: 6px 0; } .sl-head { display: flex; justify-content: space-between; font-size: 12px; }
    .sl-head b { font-variant-numeric: tabular-nums; } .sl-head b.changed { color: var(--accent); }
    .slider input { width: 100%; }
    .fx { background: var(--surface-2); border-radius: 8px; padding: 8px; margin: 10px 0; }
    .fx-title { font-size: 11px; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); margin-bottom: 4px; }
    .fx-row { display: grid; grid-template-columns: 96px 1fr 36px; gap: 6px; align-items: center; font-size: 11px; margin: 3px 0; }
    .fx-row b { text-align: right; font-variant-numeric: tabular-nums; }
    .bar { position: relative; height: 8px; background: var(--grid); border-radius: 4px; }
    .fill { height: 100%; border-radius: 4px; background: var(--accent); } .fill.low { background: var(--neg); } .fill.high { background: var(--warn); }
    .ref { position: absolute; top: -2px; width: 2px; height: 12px; background: var(--text); opacity: .5; }
    .run { width: 100%; margin-top: 8px; }
    .results { display: flex; flex-direction: column; gap: 16px; min-width: 0; }
    .empty { color: var(--muted); } .empty h2 { color: var(--text); }
    .head-row { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
    .metrics { display: grid; grid-template-columns: repeat(auto-fill, minmax(132px, 1fr)); gap: 8px; margin-top: 8px; }
    .metric { background: var(--surface-2); border-radius: 8px; padding: 8px 10px; }
    .m-label { font-size: 11px; color: var(--muted); } .m-val { font-size: 20px; font-weight: 600; font-variant-numeric: tabular-nums; }
    .grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; } @media (max-width: 1300px) { .grid2 { grid-template-columns: 1fr; } }
    .mt { margin-top: 14px; }
    .wm { font-size: 12px; color: var(--muted); margin-top: 8px; } .pill { background: var(--surface-2); border-radius: 10px; padding: 1px 8px; margin-left: 4px; color: var(--text); }
    table.bands { width: 100%; border-collapse: collapse; font-size: 12px; }
    .bands th, .bands td { padding: 3px 6px; text-align: left; border-bottom: 1px solid var(--grid); position: relative; }
    .bands td span { position: relative; font-variant-numeric: tabular-nums; }
    .cellbar { position: absolute; left: 0; top: 3px; bottom: 3px; background: var(--accent); opacity: .18; border-radius: 2px; }
    .error { color: var(--neg); font-size: 12px; margin-top: 6px; }
    .spinner { width: 18px; height: 18px; border: 2px solid var(--grid); border-top-color: var(--accent); border-radius: 50%; animation: spin 1s linear infinite; display: inline-block; vertical-align: middle; margin-right: 8px; }
    @keyframes spin { to { transform: rotate(360deg); } }
  `],
})
export class SimulatePage {
  private api = inject(Api);
  private state = inject(AppState);
  readonly nms = NEUROMODULATORS;
  readonly bandNames = ['delta', 'theta', 'alpha', 'beta', 'gamma'];
  readonly fxRows = [
    { key: 'pfcEfficacy', label: 'PFC control', ref: 1, max: 1.3 },
    { key: 'hippocampalEfficacy', label: 'Hippocampus', ref: 1, max: 1.3 },
    { key: 'corticalGain', label: 'Cortical gain', ref: 1, max: 2 },
    { key: 'negativityBias', label: 'Negativity bias', ref: 0.05, max: 1 },
    { key: 'adaptationScale', label: 'Thought fatigue', ref: 1, max: 1.6 },
    { key: 'neuralNoise', label: 'Neural noise', ref: 0.04, max: 0.25 },
    { key: 'sensoryPrecision', label: 'Sensory trust', ref: 1, max: 3 },
    { key: 'priorPrecision', label: 'Prior trust', ref: 1, max: 1.2 },
  ];

  readonly scenarios = signal<Scenario[]>([]);
  readonly scenarioId = signal('baseline_rest');
  readonly duration = signal(60);
  readonly seed = signal(7);
  readonly levels = signal<Record<string, number>>(this.baseLevels({}));
  readonly effects = signal<Effects | null>(null);
  readonly result = this.state.lastRun;
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly connectome = signal<Connectome | null>(null);
  private fx$ = new Subject<Record<string, number>>();

  readonly scenario = computed(() => this.scenarios().find(s => s.id === this.scenarioId()) ?? null);
  readonly traitList = computed(() => Object.entries(this.scenario()?.traits ?? {}).map(([k, v]) => ({
    k, v, label: k === 'attentionTraining' ? 'attention ×' : k === 'metaAwareness' ? 'meta-awareness' : k,
    hint: k === 'attentionTraining' ? 'Multiplier on PFC/ACC top-down attention to the goal'
      : k === 'metaAwareness' ? 'Notices mind-wandering after ~' + (4 / v).toFixed(1) + ' s and returns to the anchor' : '',
  })));
  readonly groups = computed(() => {
    const m = new Map<string, Scenario[]>();
    for (const s of this.scenarios()) m.set(s.category, [...(m.get(s.category) ?? []), s]);
    return [...m.entries()].map(([cat, items]) => ({ cat, items }));
  });

  constructor() {
    this.api.scenarios().subscribe(s => {
      this.scenarios.set(s);
      // deep links: ?scenario=acute_stress&autorun
      const q = new URLSearchParams(location.search);
      const id = q.get('scenario');
      if (id && s.some(x => x.id === id)) this.pickScenario(id);
      if (q.has('autorun')) this.run();
    });
    this.api.connectome().subscribe(c => this.connectome.set(c));
    this.fx$.pipe(debounceTime(120), switchMap(l => this.api.effects(l))).subscribe(fx => this.effects.set(fx));
    this.fx$.next(this.levels());
  }

  private baseLevels(setpoints: Record<string, number>): Record<string, number> {
    const l: Record<string, number> = {};
    for (const n of NEUROMODULATORS) l[n.key] = setpoints[n.key] ?? n.base;
    return l;
  }
  pickScenario(id: string) {
    this.scenarioId.set(id);
    const s = this.scenario();
    if (s) { this.duration.set(s.defaultDurationSec); this.levels.set(this.baseLevels(s.setpoints)); this.fx$.next(this.levels()); }
  }
  resetChem() { this.levels.set(this.baseLevels(this.scenario()?.setpoints ?? {})); this.fx$.next(this.levels()); }
  setLevel(k: string, v: number) { this.levels.set({ ...this.levels(), [k]: v }); this.fx$.next(this.levels()); }
  isChanged(k: string) { const base = this.baseLevels(this.scenario()?.setpoints ?? {}); return Math.abs(base[k] - this.levels()[k]) > 1e-6; }
  barPct(v: number, max: number) { return Math.max(0, Math.min(100, (v / max) * 100)); }

  run() {
    const base = this.baseLevels(this.scenario()?.setpoints ?? {});
    const overrides: Record<string, number> = {};
    for (const [k, v] of Object.entries(this.levels())) if (Math.abs(v - base[k]) > 1e-6 || this.scenario()?.setpoints[k] !== undefined) overrides[k] = v;
    this.loading.set(true); this.error.set(null);
    this.api.simulate(this.scenarioId(), this.duration(), this.seed(), overrides).subscribe({
      next: r => {
        this.state.lastRun.set(r); this.state.lastOverrides.set(overrides); this.loading.set(false);
        this.state.aiContext.set({ label: r.scenario.name, payload: { scenarioName: r.scenario.name, metrics: r.metrics, overrides } });
      },
      error: e => { this.error.set(e?.error?.message ?? e?.message ?? 'Simulation failed — is the backend running on :8090?'); this.loading.set(false); },
    });
  }

  askAi() {
    this.state.pendingQuestion.set(`Explain what happened in this "${this.result()?.scenario.name}" run: how did the chemistry shape the thoughts, and how does it compare with what is known about real brains?`);
    this.state.tab.set('ask');
  }

  readonly metricCards = computed(() => {
    const m = this.result()?.metrics ?? {};
    return METRICS.filter(x => x.key in m).map(x => ({ ...x, value: fmtMetric(m[x.key] as number | null, x.fmt) }));
  });
  readonly spans = computed(() => (this.result()?.scenario.events ?? []).filter(e => e.type === 'THREAT' || e.type === 'SLEEP')
    .map(e => ({ start: e.start, end: e.end, color: e.type === 'THREAT' ? '#d1495b' : '#765aa0' })));
  private toSeries(rec: Record<string, number[]> | undefined, keys?: string[]): Series[] {
    if (!rec) return [];
    return (keys ?? Object.keys(rec)).filter(k => rec[k]).map((k, i) => ({ name: k, values: rec[k], color: PALETTE[i % PALETTE.length] }));
  }
  readonly nmSeries = computed(() => this.toSeries(this.result()?.neuromodulators, ['dopamine', 'serotonin', 'norepinephrine', 'acetylcholine', 'cortisol', 'adenosine']));
  readonly fxSeries = computed(() => this.toSeries(this.result()?.effects));
  readonly regionSeries = computed(() => this.toSeries(this.result()?.regions, ['PFC', 'DMN', 'AMY', 'HPC', 'STR', 'SENS']));
  readonly boldSeries = computed(() => this.toSeries(this.result()?.bold, ['PFC', 'DMN', 'AMY', 'HPC']));
  readonly conceptSeries = computed(() => {
    const ca = this.result()?.conceptActivity; if (!ca) return [];
    const top = Object.entries(ca).map(([k, v]) => [k, v.reduce((a, b) => a + b, 0)] as const).sort((a, b) => b[1] - a[1]).slice(0, 6).map(x => x[0]);
    return this.toSeries(ca, top);
  });
}
