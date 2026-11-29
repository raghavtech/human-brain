import { Component, computed, input, signal } from '@angular/core';

/** Correlation-matrix heatmap with a diverging scale (−1 red … 0 neutral … +1 blue). */
@Component({
  selector: 'heat-map',
  template: `
    <div class="wrap">
      <svg [attr.viewBox]="'0 0 ' + size() + ' ' + size()">
        @for (c of cells(); track c.k) {
          <rect [attr.x]="c.x" [attr.y]="c.y" [attr.width]="cell()" [attr.height]="cell()" [attr.fill]="c.fill"
                (mouseenter)="hover.set(c)" (mouseleave)="hover.set(null)" />
        }
        @for (l of labels(); let i = $index; track l) {
          <text [attr.x]="M - 4" [attr.y]="M + i * cell() + cell() * 0.7" text-anchor="end" class="lbl">{{ l }}</text>
          <text [attr.x]="M + i * cell() + cell() * 0.5" [attr.y]="M - 4" text-anchor="start" class="lbl"
                [attr.transform]="'rotate(-60 ' + (M + i * cell() + cell() * 0.5) + ' ' + (M - 4) + ')'">{{ l }}</text>
        }
      </svg>
      <div class="readout">
        @if (hover(); as h) { {{ labels()[h.i] }} ↔ {{ labels()[h.j] }}: <b>{{ h.v.toFixed(2) }}</b> }
        @else { Hover a cell · blue = co-active, red = anti-correlated }
      </div>
    </div>`,
  styles: [`
    .wrap { width: 100%; max-width: 420px; }
    svg { width: 100%; display: block; }
    .lbl { font-size: 9px; fill: var(--muted); }
    rect { stroke: var(--surface); stroke-width: .5; }
    .readout { font-size: 12px; color: var(--muted); min-height: 18px; }
  `],
})
export class HeatMap {
  readonly matrix = input.required<number[][]>();
  readonly labels = input.required<string[]>();
  readonly M = 46;
  readonly hover = signal<{ i: number; j: number; v: number } | null>(null);
  readonly cell = computed(() => 18);
  readonly size = computed(() => this.M + this.cell() * this.labels().length + 4);
  readonly cells = computed(() => {
    const out: any[] = [], m = this.matrix(), c = this.cell();
    m.forEach((row, i) => row.forEach((v, j) => out.push({ k: i * 100 + j, i, j, v, x: this.M + j * c, y: this.M + i * c, fill: diverging(v) })));
    return out;
  });
}

function diverging(v: number): string {
  const t = Math.max(-1, Math.min(1, v));
  const neutral = [236, 238, 241], pos = [37, 99, 175], neg = [200, 55, 60];
  const target = t >= 0 ? pos : neg, a = Math.abs(t);
  return `rgb(${neutral.map((n, i) => Math.round(n + (target[i] - n) * a)).join(',')})`;
}
