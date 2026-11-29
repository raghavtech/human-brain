import { Component, computed, input, signal } from '@angular/core';

export interface Series { name: string; values: number[]; color: string; dashed?: boolean; }

/** Lightweight responsive SVG line chart with legend toggles and hover read-out. */
@Component({
  selector: 'line-chart',
  template: `
    <div class="chart">
      @if (title()) { <div class="chart-title">{{ title() }}</div> }
      <svg [attr.viewBox]="'0 0 ' + W + ' ' + height()" preserveAspectRatio="none" (mousemove)="hover($event)" (mouseleave)="hoverIdx.set(-1)">
        @for (t of yTicks(); track t.v) {
          <line [attr.x1]="P" [attr.x2]="W - 8" [attr.y1]="t.y" [attr.y2]="t.y" class="grid" />
          <text [attr.x]="P - 6" [attr.y]="t.y + 3" class="tick" text-anchor="end">{{ t.label }}</text>
        }
        @for (t of xTicks(); track t.v) {
          <text [attr.x]="t.x" [attr.y]="height() - 4" class="tick" text-anchor="middle">{{ t.label }}</text>
        }
        @for (b of bands(); track $index) {
          <rect [attr.x]="b.x" [attr.width]="b.w" [attr.y]="8" [attr.height]="height() - 30" [attr.fill]="b.color" opacity="0.10" />
        }
        @for (s of paths(); track s.name) {
          <path [attr.d]="s.d" [attr.stroke]="s.color" fill="none" stroke-width="1.6" [attr.stroke-dasharray]="s.dashed ? '4 3' : null" vector-effect="non-scaling-stroke" />
        }
        @if (hoverIdx() >= 0) {
          <line [attr.x1]="hx()" [attr.x2]="hx()" y1="8" [attr.y2]="height() - 22" class="cursor" />
        }
      </svg>
      <div class="legend">
        @for (s of series(); track s.name) {
          <button class="chip" [class.off]="hidden().has(s.name)" (click)="toggle(s.name)">
            <span class="swatch" [style.background]="s.color"></span>{{ s.name }}
            @if (hoverIdx() >= 0 && !hidden().has(s.name)) { <b>{{ valueAt(s) }}</b> }
          </button>
        }
      </div>
    </div>`,
  styles: [`
    .chart { width: 100%; }
    .chart-title { font-size: 12px; font-weight: 600; color: var(--muted); margin-bottom: 4px; text-transform: uppercase; letter-spacing: .04em; }
    svg { width: 100%; display: block; overflow: visible; }
    .grid { stroke: var(--grid); stroke-width: 1; vector-effect: non-scaling-stroke; }
    .tick { font-size: 10px; fill: var(--muted); }
    .cursor { stroke: var(--muted); stroke-dasharray: 2 2; vector-effect: non-scaling-stroke; }
    .legend { display: flex; flex-wrap: wrap; gap: 4px; margin-top: 4px; }
    .chip { display: inline-flex; align-items: center; gap: 5px; font-size: 11px; border: 1px solid var(--border); background: var(--surface); color: var(--text); border-radius: 10px; padding: 1px 8px; cursor: pointer; }
    .chip.off { opacity: .35; }
    .chip b { font-variant-numeric: tabular-nums; font-weight: 600; }
    .swatch { width: 9px; height: 9px; border-radius: 2px; display: inline-block; }
  `],
})
export class LineChart {
  readonly series = input.required<Series[]>();
  readonly x = input<number[]>([]);
  readonly height = input(180);
  readonly title = input('');
  readonly yMin = input<number | null>(null);
  readonly yMax = input<number | null>(null);
  readonly xUnit = input('s');
  /** Shaded spans, e.g. environment events: {start, end, color} in x units. */
  readonly spans = input<{ start: number; end: number; color: string }[]>([]);

  readonly W = 600;
  readonly P = 38;
  readonly hidden = signal(new Set<string>());
  readonly hoverIdx = signal(-1);

  private visible = computed(() => this.series().filter(s => !this.hidden().has(s.name)));
  private n = computed(() => Math.max(1, ...this.series().map(s => s.values.length)));
  private range = computed(() => {
    let lo = Infinity, hi = -Infinity;
    for (const s of this.visible()) for (const v of s.values) if (Number.isFinite(v)) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
    if (!Number.isFinite(lo)) { lo = 0; hi = 1; }
    if (this.yMin() !== null) lo = this.yMin()!;
    if (this.yMax() !== null) hi = this.yMax()!;
    if (hi - lo < 1e-9) { hi += 0.5; lo -= 0.5; }
    const pad = (hi - lo) * 0.05;
    return { lo: this.yMin() !== null ? lo : lo - pad, hi: this.yMax() !== null ? hi : hi + pad };
  });
  private xs = computed(() => { const x = this.x(); return x.length ? x : Array.from({ length: this.n() }, (_, i) => i); });
  private sx = (i: number) => this.P + (i / Math.max(1, this.n() - 1)) * (this.W - this.P - 8);
  private sy = (v: number) => { const { lo, hi } = this.range(); return 8 + (1 - (v - lo) / (hi - lo)) * (this.height() - 30); };

  readonly paths = computed(() => this.visible().map(s => ({
    name: s.name, color: s.color, dashed: s.dashed,
    d: s.values.map((v, i) => `${i ? 'L' : 'M'}${this.sx(i).toFixed(1)},${this.sy(v).toFixed(1)}`).join(''),
  })));
  readonly yTicks = computed(() => {
    const { lo, hi } = this.range();
    return [0, 0.25, 0.5, 0.75, 1].map(f => { const v = lo + f * (hi - lo); return { v, y: this.sy(v), label: fmt(v) }; });
  });
  readonly xTicks = computed(() => {
    const xs = this.xs(), n = xs.length;
    return [0, 0.25, 0.5, 0.75, 1].map(f => { const i = Math.round(f * (n - 1)); return { v: i, x: this.sx(i), label: fmt(xs[i] ?? i) + this.xUnit() }; });
  });
  readonly bands = computed(() => {
    const xs = this.xs(); if (!xs.length) return [];
    const x0 = xs[0], x1 = xs[xs.length - 1], scale = (this.W - this.P - 8) / Math.max(1e-9, x1 - x0);
    return this.spans().map(s => ({ x: this.P + (Math.max(s.start, x0) - x0) * scale, w: Math.max(1, (Math.min(s.end, x1) - Math.max(s.start, x0)) * scale), color: s.color }))
      .filter(b => b.w > 0);
  });
  readonly hx = computed(() => this.sx(this.hoverIdx()));

  hover(e: MouseEvent) {
    const svg = e.currentTarget as SVGSVGElement, r = svg.getBoundingClientRect();
    const px = ((e.clientX - r.left) / r.width) * this.W;
    const i = Math.round(((px - this.P) / (this.W - this.P - 8)) * (this.n() - 1));
    this.hoverIdx.set(Math.max(0, Math.min(this.n() - 1, i)));
  }
  valueAt(s: Series) { const v = s.values[this.hoverIdx()]; return v === undefined ? '' : fmt(v); }
  toggle(name: string) { const h = new Set(this.hidden()); h.has(name) ? h.delete(name) : h.add(name); this.hidden.set(h); }
}

function fmt(v: number): string {
  const a = Math.abs(v);
  return a >= 100 ? v.toFixed(0) : a >= 10 ? v.toFixed(1) : a >= 1 ? v.toFixed(2) : v.toFixed(2);
}
