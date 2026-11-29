import { Component, computed, effect, inject, signal } from '@angular/core';
import { Api, Answer, DesignResponse, Metrics } from '../core/api';
import { AppState, METRICS, fmtMetric } from '../core/state';

interface Turn { q: string; a?: Answer; error?: string; }

@Component({
  selector: 'page-ask',
  template: `
  <div class="layout">
    <section class="panel chat">
      <div class="head">
        <h2>Ask the AI neuroscientist</h2>
        <span class="badge" [class.on]="status()?.['clientReady']">{{ status()?.['clientReady'] ? (status()?.['provider'] === 'ollama' ? 'Local model · ' : 'Claude · ') + status()?.['model'] : 'offline: retrieval only' }}</span>
      </div>
      <p class="muted">Answers are grounded with retrieval-augmented generation: your question (and the current run's metrics) retrieve passages from a curated neuroscience knowledge base using hybrid search ({{ status()?.['retrieval'] ?? 'BM25 + vectors' }}), and the model must cite them.</p>
      @if (ctx(); as c) {
        <label class="check"><input type="checkbox" [checked]="useRun()" (change)="useRun.set(!useRun())" /> Include current run as context: <b>{{ c.label }}</b></label>
      }
      <div class="turns">
        @for (t of turns(); track $index) {
          <div class="q">{{ t.q }}</div>
          @if (t.a; as a) {
            <div class="a">
              <div class="answer">{{ a.answer }}</div>
              @if (a.model) { <div class="by">answered by {{ a.model }}</div> }
              @if (a.note) { <div class="note">{{ a.note }}</div> }
              <details><summary>{{ a.sources.length }} sources retrieved</summary>
                @for (s of a.sources; track s.rank) {
                  <div class="src"><b>[{{ s.rank }}] {{ s.docTitle }} — {{ s.section }}</b> <span class="muted">relevance {{ (s.score * 100).toFixed(0) }}%</span><p>{{ s.text }}</p></div>
                }
              </details>
            </div>
          } @else if (t.error) { <div class="a error">{{ t.error }}</div> }
          @else { <div class="a muted">Retrieving evidence and thinking…</div> }
        }
      </div>
      <div class="suggest">
        @for (s of suggestions; track s) { <button class="chip" (click)="question.set(s)">{{ s }}</button> }
      </div>
      <div class="input">
        <textarea rows="3" [value]="question()" (input)="question.set($any($event.target).value)" (keydown.enter)="$event.preventDefault(); send()" placeholder="e.g. Why does stress make thoughts sticky and negative?"></textarea>
        <div class="btns">
          <button class="primary" (click)="send()" [disabled]="!question().trim()">Ask</button>
          <button (click)="designIt()" [disabled]="!question().trim() || designing()" title="Turn the question into a runnable experiment">{{ designing() ? 'Designing…' : 'Design experiment' }}</button>
        </div>
      </div>
    </section>

    <aside class="panel">
      <h3>AI experiment designer</h3>
      <p class="muted">Turns a research question into a concrete, validated simulation, with a hypothesis, manipulation, control and predicted outcomes, and then runs it so you can check the prediction.</p>
      @if (design(); as d) {
        <div class="design">
          <div class="mode">{{ d.mode === 'offline' ? 'Keyword-based design (offline)' : 'Designed by ' + d.model }}</div>
          <p><b>Hypothesis.</b> {{ d.design.hypothesis }}</p>
          <p><b>Run</b> <code>{{ d.design.scenarioId }}</code> vs control <code>{{ d.design.controlScenarioId }}</code> for {{ d.design.durationSec }} s</p>
          @if (d.design.settings.length) { <p><b>Chemistry:</b> @for (s of d.design.settings; track s.name) { <code>{{ s.name }}={{ s.level }}</code> } </p> }
          <p><b>Predictions</b></p><ul>@for (p of d.design.predictions; track p) { <li>{{ p }}</li> }</ul>
          <p class="muted">{{ d.design.rationale }}</p>
          <button class="primary" (click)="runDesign()" [disabled]="runningDesign()">{{ runningDesign() ? 'Running both brains…' : 'Run experiment' }}</button>
        </div>
      }
      @if (designResult(); as dr) {
        <table>
          <thead><tr><th>Metric</th><th>Experiment</th><th>Control</th><th>Δ</th></tr></thead>
          <tbody>
            @for (row of dr; track row.key) {
              <tr><td [title]="row.hint">{{ row.label }}</td><td>{{ row.exp }}</td><td>{{ row.ctrl }}</td>
                <td [class.up]="row.delta > 0.001" [class.down]="row.delta < -0.001">{{ row.delta > 0 ? '▲' : row.delta < 0 ? '▼' : '·' }}</td></tr>
            }
          </tbody>
        </table>
      }
    </aside>
  </div>`,
  styles: [`
    .layout { display: grid; grid-template-columns: 1fr 380px; gap: 16px; align-items: start; }
    @media (max-width: 1100px) { .layout { grid-template-columns: 1fr; } }
    .head { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
    .badge { font-size: 11px; padding: 2px 10px; border-radius: 10px; background: var(--surface-2); color: var(--muted); } .badge.on { background: rgba(42,157,143,.18); color: #2a9d8f; }
    .check { font-size: 13px; display: flex; gap: 6px; align-items: center; margin: 6px 0; }
    .turns { display: flex; flex-direction: column; gap: 10px; margin: 12px 0; }
    .q { align-self: flex-end; background: var(--accent); color: #fff; padding: 8px 12px; border-radius: 12px 12px 2px 12px; max-width: 80%; font-size: 14px; }
    .a { background: var(--surface-2); padding: 10px 14px; border-radius: 12px 12px 12px 2px; font-size: 14px; }
    .answer { white-space: pre-wrap; line-height: 1.5; }
    .note { font-size: 12px; color: var(--warn); margin-top: 8px; } .by { font-size: 11px; color: var(--muted); margin-top: 6px; }
    details { margin-top: 8px; font-size: 12px; } .src { margin: 8px 0; } .src p { margin: 4px 0; color: var(--muted); white-space: pre-wrap; }
    .suggest { display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 8px; }
    .chip { font-size: 12px; border-radius: 12px; padding: 3px 10px; }
    .input textarea { width: 100%; box-sizing: border-box; font: inherit; padding: 8px; border-radius: 8px; border: 1px solid var(--border); background: var(--surface); color: var(--text); }
    .btns { display: flex; gap: 8px; margin-top: 6px; }
    .design { font-size: 13px; } .mode { font-size: 11px; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); }
    code { background: var(--surface-2); padding: 1px 5px; border-radius: 4px; margin-right: 4px; }
    table { width: 100%; border-collapse: collapse; font-size: 12px; margin-top: 12px; }
    th, td { padding: 3px 6px; border-bottom: 1px solid var(--grid); text-align: right; font-variant-numeric: tabular-nums; } th:first-child, td:first-child { text-align: left; }
    .up { color: #2a9d8f; } .down { color: var(--neg); } .error { color: var(--neg); }
  `],
})
export class AskPage {
  private api = inject(Api);
  private state = inject(AppState);
  readonly ctx = this.state.aiContext;
  readonly status = signal<Record<string, unknown> | null>(null);
  readonly question = signal('');
  readonly turns = signal<Turn[]>([]);
  readonly useRun = signal(true);
  readonly design = signal<DesignResponse | null>(null);
  readonly designing = signal(false);
  readonly runningDesign = signal(false);
  readonly designResult = signal<{ key: string; label: string; hint: string; exp: string; ctrl: string; delta: number }[] | null>(null);
  readonly suggestions = [
    'How does a thought form and why does it end?',
    'Why does chronic stress impair memory?',
    'What do psychedelics change about perception?',
    'Why does fear come back after extinction?',
    'How does caffeine interact with sleep pressure?',
  ];

  constructor() {
    this.api.aiStatus().subscribe(s => this.status.set(s));
    effect(() => {
      const q = this.state.pendingQuestion();
      if (q) { this.state.pendingQuestion.set(null); this.question.set(q); queueMicrotask(() => this.send()); }
    });
  }

  send() {
    const q = this.question().trim(); if (!q) return;
    const c = this.ctx();
    const ctx = c && this.useRun() ? c.payload : null;
    const idx = this.turns().length;
    this.turns.set([...this.turns(), { q }]);
    this.question.set('');
    this.api.ask(q, ctx).subscribe({
      next: a => this.patch(idx, { q, a }),
      error: e => this.patch(idx, { q, error: e?.error?.message ?? 'Request failed — is the backend running?' }),
    });
  }
  private patch(i: number, t: Turn) { const ts = [...this.turns()]; ts[i] = t; this.turns.set(ts); }

  designIt() {
    this.designing.set(true); this.designResult.set(null);
    this.api.design(this.question().trim()).subscribe({ next: d => { this.design.set(d); this.designing.set(false); }, error: () => this.designing.set(false) });
  }

  runDesign() {
    const d = this.design()?.design; if (!d) return;
    this.runningDesign.set(true);
    const overrides = Object.fromEntries(d.settings.map(s => [s.name, s.level]));
    let exp: Metrics | null = null, ctrl: Metrics | null = null;
    const done = () => {
      if (!exp || !ctrl) return;
      this.designResult.set(METRICS.map(m => {
        const a = exp![m.key] as number | null, b = ctrl![m.key] as number | null;
        return { key: m.key, label: m.label, hint: m.hint, exp: fmtMetric(a, m.fmt), ctrl: fmtMetric(b, m.fmt), delta: (a ?? 0) - (b ?? 0) };
      }));
      this.runningDesign.set(false);
    };
    this.api.simulate(d.scenarioId, d.durationSec, 7, overrides).subscribe(r => {
      exp = r.metrics; this.state.lastRun.set(r); this.state.lastOverrides.set(overrides);
      this.state.aiContext.set({ label: r.scenario.name, payload: { scenarioName: r.scenario.name, metrics: r.metrics, overrides } });
      done();
    });
    this.api.simulate(d.controlScenarioId, d.durationSec, 7, {}).subscribe(r => { ctrl = r.metrics; done(); });
  }
}
