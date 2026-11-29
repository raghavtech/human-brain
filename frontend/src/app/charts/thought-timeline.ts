import { Component, computed, input, signal } from '@angular/core';
import { SimEvent, ThoughtEvent } from '../core/api';
import { valenceColor } from '../core/state';

/** The stream of consciousness: each conscious thought as a block coloured by emotional valence. */
@Component({
  selector: 'thought-timeline',
  template: `
    <div class="tl">
      <div class="track events">
        @for (e of envBlocks(); track $index) {
          <div class="env" [class]="'env ' + e.cls" [style.left.%]="e.left" [style.width.%]="e.width" [title]="e.label">{{ e.width > 6 ? e.label : '' }}</div>
        }
      </div>
      <div class="track thoughts">
        @for (t of blocks(); track $index) {
          <div class="thought" [style.left.%]="t.left" [style.width.%]="t.width" [style.background]="t.color"
               (mouseenter)="hover.set(t.ev)" (mouseleave)="hover.set(null)">
            @if (t.width > 3.2) { <span>{{ t.ev.concept }}</span> }
          </div>
        }
      </div>
      <div class="axis"><span>0 s</span><span>{{ (duration() / 2).toFixed(0) }} s</span><span>{{ duration().toFixed(0) }} s</span></div>
      <div class="readout">
        @if (hover(); as h) {
          <b>{{ h.concept }}</b> · {{ h.category }} · valence {{ h.valence > 0 ? '+' : '' }}{{ h.valence }} ·
          source <i>{{ h.source }}</i> · {{ h.start.toFixed(1) }}–{{ h.end.toFixed(1) }} s
        } @else {
          Each block is one conscious thought (global-workspace ignition). Colour: red negative → grey neutral → teal positive. Top row: environment.
        }
      </div>
      <div class="sources">
        @for (s of sourceCounts(); track s.name) { <span class="src">{{ s.name }} <b>{{ s.count }}</b></span> }
      </div>
    </div>`,
  styles: [`
    .track { position: relative; height: 30px; background: var(--surface-2); border-radius: 6px; overflow: hidden; }
    .track.events { height: 18px; margin-bottom: 4px; }
    .thought { position: absolute; top: 2px; bottom: 2px; border-radius: 3px; color: #fff; font-size: 10px; display: flex; align-items: center; justify-content: center; overflow: hidden; white-space: nowrap; border-right: 1px solid var(--surface); }
    .thought span { padding: 0 2px; text-shadow: 0 0 2px rgba(0,0,0,.5); }
    .env { position: absolute; top: 2px; bottom: 2px; border-radius: 3px; font-size: 9px; color: var(--text); white-space: nowrap; overflow: hidden; padding-left: 3px; line-height: 14px; }
    .env.TASK { background: rgba(78,121,167,.25); }
    .env.CUE { background: rgba(242,142,43,.45); }
    .env.THREAT { background: rgba(209,73,91,.28); }
    .env.SLEEP { background: rgba(118,90,160,.35); }
    .axis { display: flex; justify-content: space-between; font-size: 10px; color: var(--muted); margin-top: 2px; }
    .readout { font-size: 12px; color: var(--muted); min-height: 32px; margin-top: 4px; }
    .sources { display: flex; gap: 6px; flex-wrap: wrap; }
    .src { font-size: 11px; background: var(--surface-2); border-radius: 10px; padding: 1px 8px; color: var(--muted); }
    .src b { color: var(--text); }
  `],
})
export class ThoughtTimeline {
  readonly thoughts = input.required<ThoughtEvent[]>();
  readonly events = input<SimEvent[]>([]);
  readonly duration = input.required<number>();
  readonly hover = signal<ThoughtEvent | null>(null);

  readonly blocks = computed(() => this.thoughts().map(ev => ({
    ev, left: (ev.start / this.duration()) * 100, width: Math.max(0.15, ((ev.end - ev.start) / this.duration()) * 100), color: valenceColor(ev.valence),
  })));
  readonly envBlocks = computed(() => this.events().map(e => ({
    cls: e.type, left: (e.start / this.duration()) * 100,
    width: ((Math.min(e.end, this.duration()) - e.start) / this.duration()) * 100,
    label: e.type === 'CUE' ? `cue: ${e.concept}` : e.type === 'TASK' ? `task → ${e.goals.join(', ')}` : e.type.toLowerCase(),
  })).filter(b => b.width > 0));
  readonly sourceCounts = computed(() => {
    const m = new Map<string, number>();
    for (const t of this.thoughts()) m.set(t.source, (m.get(t.source) ?? 0) + 1);
    return [...m.entries()].sort((a, b) => b[1] - a[1]).map(([name, count]) => ({ name, count }));
  });
}
