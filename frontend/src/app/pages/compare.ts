import { Component, computed, inject, signal } from '@angular/core';
import { Api, Metrics, Scenario } from '../core/api';
import { METRICS, fmtMetric } from '../core/state';

interface Row { id: string; name: string; metrics: Metrics; expectations: string[]; }

@Component({
  selector: 'page-compare',
  template: `
  <div class="panel">
    <h2>Compare situations</h2>
    <p class="muted">Every situation runs with the same random seed, so differences come from chemistry and environment, not chance.</p>
    <div class="picker">
      @for (s of scenarios(); track s.id) {
        <label class="check"><input type="checkbox" [checked]="selected().has(s.id)" (change)="toggle(s.id)" /> {{ s.name }}</label>
      }
    </div>
    <div class="row">
      <label>Duration <input type="number" min="10" max="120" [value]="duration()" (change)="duration.set(+$any($event.target).value)" /> s</label>
      <button class="primary" (click)="run()" [disabled]="loading() || !selected().size">{{ loading() ? 'Running ' + selected().size + ' brains…' : 'Run comparison' }}</button>
    </div>
  </div>
  @if (rows().length) {
    <div class="panel">
      <div class="row"><h3>Metric</h3>
        <select [value]="metric()" (change)="metric.set($any($event.target).value)">
          @for (m of metricDefs; track m.key) { <option [value]="m.key">{{ m.label }}</option> }
        </select>
        <span class="muted">{{ metricDef().hint }}</span>
      </div>
      <div class="bars">
        @for (r of sorted(); track r.id) {
          <div class="bar-row">
            <span class="name">{{ r.name }}</span>
            <div class="track"><div class="fill" [style.width.%]="pct(r)" [class.neg]="(r.metrics[metric()] ?? 0) < 0"></div></div>
            <b>{{ fmt(r.metrics[metric()]) }}</b>
          </div>
        }
      </div>
    </div>
    <div class="panel scroll">
      <h3>All metrics</h3>
      <table>
        <thead><tr><th>Situation</th>@for (m of metricDefs; track m.key) { <th [title]="m.hint">{{ m.label }}</th> }</tr></thead>
        <tbody>
          @for (r of rows(); track r.id) {
            <tr><td class="name">{{ r.name }}</td>
              @for (m of metricDefs; track m.key) { <td [style.background]="shade(m.key, r.metrics[m.key])">{{ fmtK(m.key, r.metrics[m.key]) }}</td> }
            </tr>
          }
        </tbody>
      </table>
      <p class="muted small">Cell shading: darker = higher within each column.</p>
    </div>
    <div class="panel">
      <h3>What the literature predicts</h3>
      @for (r of rows(); track r.id) {
        <div class="exp"><b>{{ r.name }}</b><ul>@for (e of r.expectations; track e) { <li>{{ e }}</li> }</ul></div>
      }
    </div>
  }`,
  styles: [`
    .picker { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 4px 12px; margin: 10px 0; }
    .check { font-size: 13px; display: flex; gap: 6px; align-items: center; }
    .row { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; } .row input { width: 70px; }
    .bars { margin-top: 10px; }
    .bar-row { display: grid; grid-template-columns: 260px 1fr 70px; gap: 10px; align-items: center; margin: 4px 0; font-size: 13px; }
    .bar-row b { text-align: right; font-variant-numeric: tabular-nums; }
    .track { height: 14px; background: var(--surface-2); border-radius: 4px; overflow: hidden; }
    .fill { height: 100%; background: var(--accent); border-radius: 4px; } .fill.neg { background: var(--neg); }
    .scroll { overflow-x: auto; }
    table { border-collapse: collapse; font-size: 12px; white-space: nowrap; }
    th, td { padding: 4px 8px; border-bottom: 1px solid var(--grid); text-align: right; font-variant-numeric: tabular-nums; }
    th:first-child, td.name { text-align: left; } th { font-weight: 600; color: var(--muted); }
    .exp { font-size: 13px; margin: 6px 0; } .exp ul { margin: 2px 0 8px; padding-left: 20px; color: var(--muted); }
    .small { font-size: 11px; }
  `],
})
export class ComparePage {
  private api = inject(Api);
  readonly metricDefs = METRICS;
  readonly scenarios = signal<Scenario[]>([]);
  readonly selected = signal(new Set(['baseline_rest', 'focused_task', 'acute_stress', 'chronic_stress', 'sleep_deprivation', 'depression_like', 'psychedelic_like']));
  readonly duration = signal(60);
  readonly loading = signal(false);
  readonly rows = signal<Row[]>([]);
  readonly metric = signal('ruminationIndex');
  readonly metricDef = computed(() => METRICS.find(m => m.key === this.metric())!);

  constructor() { this.api.scenarios().subscribe(s => this.scenarios.set(s)); }

  toggle(id: string) { const s = new Set(this.selected()); s.has(id) ? s.delete(id) : s.add(id); this.selected.set(s); }
  run() {
    this.loading.set(true);
    this.api.compare([...this.selected()], this.duration(), 7).subscribe({
      next: r => { this.rows.set(Object.entries(r.scenarios).map(([id, v]) => ({ id, ...v }))); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }
  readonly sorted = computed(() => [...this.rows()].sort((a, b) => ((b.metrics[this.metric()] ?? -1e9) as number) - ((a.metrics[this.metric()] ?? -1e9) as number)));
  private extent(key: string) {
    const v = this.rows().map(r => r.metrics[key]).filter((x): x is number => x !== null && x !== undefined);
    return { lo: Math.min(0, ...v), hi: Math.max(...v, 1e-9) };
  }
  pct(r: Row) { const v = r.metrics[this.metric()]; if (v === null || v === undefined) return 0; const { hi, lo } = this.extent(this.metric()); return (Math.abs(v) / Math.max(Math.abs(hi), Math.abs(lo))) * 100; }
  fmt(v: number | null | undefined) { return fmtMetric(v, this.metricDef().fmt); }
  fmtK(k: string, v: number | null | undefined) { return fmtMetric(v, METRICS.find(m => m.key === k)!.fmt); }
  shade(k: string, v: number | null | undefined) {
    if (v === null || v === undefined) return 'transparent';
    const { lo, hi } = this.extent(k), t = (v - lo) / (hi - lo || 1);
    return `rgba(78,121,167,${(0.05 + 0.4 * t).toFixed(2)})`;
  }
}
