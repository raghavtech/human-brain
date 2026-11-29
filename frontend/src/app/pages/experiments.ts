import { Component, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { Api } from '../core/api';
import { NEUROMODULATORS, PALETTE } from '../core/state';
import { LineChart, Series } from '../charts/line-chart';
import { SpikeRaster } from '../charts/raster';

type Exp = 'fear' | 'bandit' | 'perception' | 'column' | 'decision';

@Component({
  selector: 'page-experiments',
  imports: [LineChart, SpikeRaster, DecimalPipe],
  template: `
  <div class="tabs sub">
    @for (e of exps; track e.id) { <button [class.active]="exp() === e.id" (click)="exp.set(e.id)">{{ e.label }}</button> }
  </div>

  @switch (exp()) {
    @case ('fear') {
      <div class="panel">
        <h2>Fear conditioning, extinction &amp; relapse</h2>
        <p class="muted">A tone is paired with a shock (acquisition), then presented alone (extinction). After a 7-day delay we test whether fear returns. Extinction is modelled as new vmPFC learning that inhibits, but never erases, the amygdala memory.</p>
        <button class="primary" (click)="runFear()">Run protocol</button>
        @if (fear(); as f) {
          <line-chart [series]="fearSeries()" [height]="220" xUnit="" title="Conditioned fear response per trial" [yMin]="0" />
          <div class="cards">
            @for (c of fearCards(); track c.name) {
              <div class="card"><b>{{ c.name }}</b><div>PFC efficacy {{ c.pfc | number: '1.2-2' }}</div>
                <div>End of extinction <b>{{ c.end | number: '1.2-2' }}</b></div><div>After 7 days <b class="warn">{{ c.rec | number: '1.2-2' }}</b></div></div>
            }
          </div>
          <p class="note">{{ f.interpretation }}</p>
        }
      </div>
    }
    @case ('bandit') {
      <div class="panel">
        <h2>Dopamine, learning &amp; risk</h2>
        <p class="muted">Basal ganglia (OpAL actor–critic) learn a 4-armed bandit (reward probabilities 0.8/0.6/0.4/0.2) and choose between a safe option (0.5 always) and a risky one (1 with p = 0.5) under different tonic dopamine levels.</p>
        <button class="primary" (click)="runBandit()">Run 100 agents per level</button>
        @if (bandit(); as b) {
          <line-chart [series]="banditSeries()" [height]="220" xUnit="" title="P(choose best arm) over trials" [yMin]="0" [yMax]="1" />
          <div class="cards">
            @for (c of banditCards(); track c.name) {
              <div class="card"><b>{{ c.name }}</b><div>Final accuracy {{ c.acc * 100 | number: '1.0-0' }}%</div><div>Risky choices <b>{{ c.risk * 100 | number: '1.0-0' }}%</b></div></div>
            }
          </div>
          <p class="note">{{ b.interpretation }}</p>
        }
      </div>
    }
    @case ('perception') {
      <div class="panel">
        <h2>Predictive perception: expectation vs evidence</h2>
        <p class="muted">The brain infers hidden causes of sensory input by minimising free energy. Its expectation conflicts with reality; precision decides who wins. Acetylcholine raises sensory precision; 5-HT2A agonists lower prior precision.</p>
        <button class="primary" (click)="runPerception()">Run inference grid</button>
        @if (perception(); as p) {
          <table class="grid">
            <thead><tr><th>sensory precision ↓ / prior precision →</th>@for (pp of priorLevels(); track pp) { <th>{{ pp }}</th> }</tr></thead>
            <tbody>
              @for (row of perceptionRows(); track row.s) {
                <tr><th>{{ row.s }}</th>
                  @for (c of row.cells; track $index) {
                    <td [style.background]="'rgba(225,87,89,' + (c.priorDominance * 0.8).toFixed(2) + ')'">
                      <b>{{ c.priorDominance * 100 | number: '1.0-0' }}%</b> prior<br /><span class="muted">error {{ c.errorVsTruth | number: '1.2-2' }}</span></td>
                  }
                </tr>
              }
            </tbody>
          </table>
          <line-chart [series]="feSeries()" [height]="180" xUnit="" title="Free energy during inference (descends to the Bayesian optimum)" />
          <p class="note">{{ p.interpretation }}</p>
        }
      </div>
    }
    @case ('column') {
      <div class="panel">
        <h2>Spiking cortical microcircuit</h2>
        <p class="muted">Izhikevich neurons: 80% regular-spiking pyramidal cells and 20% fast-spiking PV interneurons with AMPA/GABA synapses. Adjust the chemistry and watch firing patterns and rhythms change.</p>
        <div class="col-controls">
          @for (n of colNms; track n.key) {
            <label>{{ n.label }} <b>{{ colLevels()[n.key] | number: '1.2-2' }}</b>
              <input type="range" [min]="n.min" [max]="n.max" [step]="n.step" [value]="colLevels()[n.key]" (input)="setCol(n.key, +$any($event.target).value)" /></label>
          }
          <label>Thalamic drive <b>{{ drive() | number: '1.1-1' }}</b><input type="range" min="0.2" max="2.5" step="0.1" [value]="drive()" (input)="drive.set(+$any($event.target).value)" /></label>
          <label class="check"><input type="checkbox" [checked]="stdp()" (change)="stdp.set(!stdp())" /> STDP plasticity</label>
        </div>
        <button class="primary" (click)="runColumn()" [disabled]="loading()">{{ loading() ? 'Spiking…' : 'Simulate 1 s' }}</button>
        @if (column(); as c) {
          <div class="cards">
            <div class="card"><div class="muted">Pyramidal rate</div><b class="big">{{ c.excRateHz | number: '1.1-1' }} Hz</b></div>
            <div class="card"><div class="muted">Interneuron rate</div><b class="big">{{ c.inhRateHz | number: '1.1-1' }} Hz</b></div>
            <div class="card"><div class="muted">LFP peak</div><b class="big">{{ c.peakFrequencyHz | number: '1.1-1' }} Hz</b></div>
            <div class="card"><div class="muted">Synchrony</div><b class="big">{{ c.synchrony | number: '1.2-2' }}</b></div>
            <div class="card"><div class="muted">ISI CV</div><b class="big">{{ c.meanCvIsi | number: '1.2-2' }}</b></div>
            <div class="card"><div class="muted">LZ complexity</div><b class="big">{{ c.lzComplexity | number: '1.2-2' }}</b></div>
          </div>
          <spike-raster [spikes]="c.raster" [nExc]="c.nExc" [nInh]="c.nInh" [durationMs]="c.durationMs" />
          <line-chart [series]="lfpSeries()" [height]="150" xUnit="" title="Local field potential (summed synaptic current)" />
          <div class="bandrow">@for (b of colBands(); track b.name) { <span>{{ b.name }} <b>{{ b.v * 100 | number: '1.0-0' }}%</b></span> }</div>
        }
      </div>
    }
    @case ('decision') {
      <div class="panel">
        <h2>Decisions under arousal (drift–diffusion)</h2>
        <p class="muted">Noisy evidence accumulates to a bound. Norepinephrine lowers the bound (faster, sloppier), attention raises the drift rate, sleep pressure adds noise. Simulated results are checked against closed-form solutions.</p>
        <button class="primary" (click)="runDecision()">Run 1000 trials per state</button>
        @if (decision(); as d) {
          <table class="grid">
            <thead><tr><th>State</th><th>Drift</th><th>Bound</th><th>Accuracy</th><th>(analytic)</th><th>Mean RT</th><th>(analytic)</th></tr></thead>
            <tbody>
              @for (r of decisionRows(); track r.name) {
                <tr><th>{{ r.name }}</th><td>{{ r.drift | number: '1.2-2' }}</td><td>{{ r.bound | number: '1.2-2' }}</td>
                  <td><b>{{ r.accuracy * 100 | number: '1.1-1' }}%</b></td><td class="muted">{{ r.analyticAccuracy * 100 | number: '1.1-1' }}%</td>
                  <td><b>{{ r.meanRtSec * 1000 | number: '1.0-0' }} ms</b></td><td class="muted">{{ r.analyticMeanRtSec * 1000 | number: '1.0-0' }} ms</td></tr>
              }
            </tbody>
          </table>
        }
      </div>
    }
  }`,
  styles: [`
    .sub { margin-bottom: 12px; }
    .cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(170px, 1fr)); gap: 8px; margin: 12px 0; }
    .card { background: var(--surface-2); border-radius: 8px; padding: 8px 10px; font-size: 13px; }
    .card .big { font-size: 20px; } .warn { color: var(--neg); }
    .note { font-size: 13px; color: var(--muted); border-left: 3px solid var(--accent); padding-left: 10px; }
    table.grid { border-collapse: collapse; margin: 12px 0; font-size: 13px; }
    .grid th, .grid td { padding: 6px 10px; border: 1px solid var(--grid); text-align: center; font-variant-numeric: tabular-nums; }
    .col-controls { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 6px 16px; margin: 10px 0; }
    .col-controls label { font-size: 12px; display: flex; flex-direction: column; } .col-controls .check { flex-direction: row; gap: 6px; align-items: center; }
    .bandrow { display: flex; gap: 14px; font-size: 12px; color: var(--muted); margin-top: 6px; } .bandrow b { color: var(--text); }
    button.primary { margin: 8px 0; }
  `],
})
export class ExperimentsPage {
  private api = inject(Api);
  readonly exps: { id: Exp; label: string }[] = [
    { id: 'fear', label: 'Fear & extinction' }, { id: 'bandit', label: 'Dopamine & risk' }, { id: 'perception', label: 'Predictive perception' },
    { id: 'column', label: 'Spiking column' }, { id: 'decision', label: 'Decisions' },
  ];
  readonly exp = signal<Exp>('fear');
  readonly loading = signal(false);
  readonly fear = signal<any>(null);
  readonly bandit = signal<any>(null);
  readonly perception = signal<any>(null);
  readonly column = signal<any>(null);
  readonly decision = signal<any>(null);
  readonly colNms = NEUROMODULATORS.filter(n => ['norepinephrine', 'acetylcholine', 'adenosine', 'gabaTone', 'glutamateTone'].includes(n.key));
  readonly colLevels = signal<Record<string, number>>(Object.fromEntries(this.colNms.map(n => [n.key, n.base])));
  readonly drive = signal(1.0);
  readonly stdp = signal(false);

  runFear() { this.api.experiment('fear').subscribe(r => this.fear.set(r)); }
  runBandit() { this.api.experiment('bandit', { dopamineLevels: [0.5, 1.0, 1.5], trials: 200, runs: 100 }).subscribe(r => this.bandit.set(r)); }
  runPerception() { this.api.experiment('perception', { sensoryPrecisions: [0.25, 1, 4], priorPrecisions: [0.25, 1, 4] }).subscribe(r => this.perception.set(r)); }
  runDecision() { this.api.experiment('decision').subscribe(r => this.decision.set(r)); }
  setCol(k: string, v: number) { this.colLevels.set({ ...this.colLevels(), [k]: v }); }
  runColumn() {
    this.loading.set(true);
    this.api.experiment('column', { neuromodulators: this.colLevels(), durationMs: 1000, thalamicDrive: this.drive(), stdp: this.stdp() })
      .subscribe({ next: r => { this.column.set(r); this.loading.set(false); }, error: () => this.loading.set(false) });
  }

  readonly fearSeries = computed<Series[]>(() => {
    const f = this.fear(); if (!f) return [];
    return Object.entries<any>(f.conditions).map(([name, c], i) => ({ name, color: PALETTE[[0, 1, 3][i] ?? i], values: [...c.acquisition, ...c.extinction, c.spontaneousRecovery] }));
  });
  readonly fearCards = computed(() => Object.entries<any>(this.fear()?.conditions ?? {}).map(([name, c]) => ({ name, pfc: c.pfcEfficacy, end: c.endOfExtinction, rec: c.spontaneousRecovery })));
  readonly banditSeries = computed<Series[]>(() => Object.entries<any>(this.bandit()?.conditions ?? {}).map(([name, c], i) => ({ name, color: PALETTE[i], values: c.bestArmChoiceCurve })));
  readonly banditCards = computed(() => Object.entries<any>(this.bandit()?.conditions ?? {}).map(([name, c]) => ({ name, acc: c.finalAccuracy, risk: c.riskyChoiceRate })));
  readonly priorLevels = computed(() => [...new Set<number>((this.perception()?.grid ?? []).map((g: any) => g.priorPrecision))]);
  readonly perceptionRows = computed(() => {
    const g = this.perception()?.grid ?? [];
    const sens = [...new Set<number>(g.map((x: any) => x.sensoryPrecision))];
    return sens.map(s => ({ s, cells: g.filter((x: any) => x.sensoryPrecision === s) }));
  });
  readonly feSeries = computed<Series[]>(() => (this.perception()?.grid ?? []).filter((g: any) => g.sensoryPrecision === 1)
    .map((g: any, i: number) => ({ name: `prior precision ${g.priorPrecision}`, color: PALETTE[i], values: g.freeEnergy })));
  readonly lfpSeries = computed<Series[]>(() => { const c = this.column(); return c ? [{ name: 'LFP', color: PALETTE[0], values: c.lfp }, { name: 'population rate (Hz)', color: PALETTE[1], values: c.populationRate.map((v: number) => v / 10), dashed: true }] : []; });
  readonly colBands = computed(() => Object.entries<number>(this.column()?.bandPower ?? {}).map(([name, v]) => ({ name, v })));
  readonly decisionRows = computed(() => Object.entries<any>(this.decision()?.conditions ?? {}).map(([name, c]) => ({ name, ...c })));
}
