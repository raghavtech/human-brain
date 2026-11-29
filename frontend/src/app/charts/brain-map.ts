import { Component, OnDestroy, computed, input, signal } from '@angular/core';
import { Connectome, Region } from '../core/api';

/** Schematic connectome: regions as nodes sized/coloured by activity at a scrubbable time point. */
@Component({
  selector: 'brain-map',
  template: `
    <div class="wrap">
      <svg viewBox="0 0 520 380">
        <ellipse cx="260" cy="175" rx="250" ry="168" class="outline" />
        @for (e of edges(); track e.k) {
          <line [attr.x1]="e.x1" [attr.y1]="e.y1" [attr.x2]="e.x2" [attr.y2]="e.y2"
                [attr.stroke]="e.inh ? 'var(--neg)' : 'var(--edge)'" [attr.stroke-width]="0.5 + e.w * 2.2"
                [attr.stroke-dasharray]="e.inh ? '3 2' : null" opacity="0.55" />
        }
        @for (n of nodes(); track n.id) {
          <g (mouseenter)="hovered.set(n.region)" (mouseleave)="hovered.set(null)" class="node">
            <circle [attr.cx]="n.x" [attr.cy]="n.y" [attr.r]="9 + n.level * 16" [attr.fill]="n.fill" opacity="0.92" />
            <text [attr.x]="n.x" [attr.y]="n.y + 3.5" text-anchor="middle" class="id">{{ n.id }}</text>
          </g>
        }
      </svg>
      <div class="controls">
        <button (click)="togglePlay()">{{ playing() ? '❚❚' : '▶' }}</button>
        <input type="range" min="0" [max]="maxIdx()" [value]="idx()" (input)="scrub($event)" />
        <span class="t">t = {{ timeLabel() }}</span>
      </div>
      <div class="info">
        @if (hovered(); as r) { <b>{{ r.name }}</b> — {{ r.function }} }
        @else { Node size and colour = neural-mass activity. Dashed red = inhibitory projection. Hover a region. }
      </div>
    </div>`,
  styles: [`
    .wrap { width: 100%; }
    svg { width: 100%; display: block; }
    .outline { fill: var(--surface-2); stroke: var(--border); }
    .id { font-size: 9px; font-weight: 700; fill: #fff; pointer-events: none; paint-order: stroke; stroke: rgba(0,0,0,.35); stroke-width: 2px; }
    .node { cursor: default; }
    .controls { display: flex; align-items: center; gap: 8px; }
    .controls input { flex: 1; }
    .controls button { width: 34px; }
    .t { font-size: 12px; color: var(--muted); font-variant-numeric: tabular-nums; min-width: 64px; }
    .info { font-size: 12px; color: var(--muted); min-height: 32px; margin-top: 4px; }
  `],
})
export class BrainMap implements OnDestroy {
  readonly connectome = input.required<Connectome>();
  readonly activity = input.required<Record<string, number[]>>();
  readonly time = input<number[]>([]);
  readonly idx = signal(0);
  readonly playing = signal(false);
  readonly hovered = signal<Region | null>(null);
  private timer: any = null;

  readonly maxIdx = computed(() => Math.max(0, (Object.values(this.activity())[0]?.length ?? 1) - 1));
  readonly timeLabel = computed(() => `${(this.time()[this.idx()] ?? this.idx()).toFixed(1)} s`);
  private pos = (r: Region) => ({ x: 30 + r.x * 460, y: 30 + r.y * 300 });
  private extent = computed(() => {
    let lo = Infinity, hi = -Infinity;
    for (const v of Object.values(this.activity())) for (const x of v) { lo = Math.min(lo, x); hi = Math.max(hi, x); }
    return { lo, hi: hi > lo ? hi : lo + 1 };
  });
  readonly nodes = computed(() => {
    const { lo, hi } = this.extent();
    return this.connectome().regions.map(r => {
      const v = this.activity()[r.id]?.[this.idx()] ?? 0, level = (v - lo) / (hi - lo);
      return { id: r.id, region: r, ...this.pos(r), level, fill: heat(level) };
    });
  });
  readonly edges = computed(() => {
    const regs = this.connectome().regions, w = this.connectome().weights, out: any[] = [];
    for (let t = 0; t < regs.length; t++) for (let s = 0; s < regs.length; s++) {
      if (w[t][s] === 0) continue;
      const a = this.pos(regs[s]), b = this.pos(regs[t]);
      out.push({ k: t * 100 + s, x1: a.x, y1: a.y, x2: b.x, y2: b.y, w: Math.abs(w[t][s]), inh: w[t][s] < 0 });
    }
    return out;
  });

  scrub(e: Event) { this.idx.set(+(e.target as HTMLInputElement).value); }
  togglePlay() {
    if (this.playing()) { clearInterval(this.timer); this.playing.set(false); return; }
    this.playing.set(true);
    this.timer = setInterval(() => this.idx.set(this.idx() >= this.maxIdx() ? 0 : this.idx() + 1), 50);
  }
  ngOnDestroy() { clearInterval(this.timer); }
}

/** Sequential colour scale (cool → warm) for activity. */
function heat(t: number): string {
  const stops = [[68, 90, 160], [52, 150, 170], [120, 190, 110], [240, 180, 60], [220, 80, 60]];
  const x = Math.max(0, Math.min(0.9999, t)) * (stops.length - 1), i = Math.floor(x), f = x - i;
  return `rgb(${stops[i].map((c, k) => Math.round(c + (stops[i + 1][k] - c) * f)).join(',')})`;
}
