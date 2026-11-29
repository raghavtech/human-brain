import { AfterViewInit, Component, ElementRef, effect, input, viewChild } from '@angular/core';

/** Spike raster on canvas (thousands of spikes): excitatory dots blue, inhibitory red. */
@Component({
  selector: 'spike-raster',
  template: `<canvas #c width="1200" height="320"></canvas>
             <div class="cap">Each dot is one action potential. Rows 0–{{ nExc() - 1 }}: pyramidal (blue); above: PV interneurons (red).</div>`,
  styles: [`canvas { width: 100%; height: 220px; background: var(--surface-2); border-radius: 6px; display: block; } .cap { font-size: 12px; color: var(--muted); margin-top: 4px; }`],
})
export class SpikeRaster implements AfterViewInit {
  readonly spikes = input.required<number[][]>();
  readonly nExc = input.required<number>();
  readonly nInh = input.required<number>();
  readonly durationMs = input.required<number>();
  private canvas = viewChild.required<ElementRef<HTMLCanvasElement>>('c');
  private ready = false;

  constructor() { effect(() => { this.spikes(); if (this.ready) this.draw(); }); }
  ngAfterViewInit() { this.ready = true; this.draw(); }

  private draw() {
    const cv = this.canvas().nativeElement, ctx = cv.getContext('2d')!;
    const n = this.nExc() + this.nInh(), W = cv.width, H = cv.height;
    ctx.clearRect(0, 0, W, H);
    for (const [t, i] of this.spikes()) {
      ctx.fillStyle = i < this.nExc() ? '#4e79a7' : '#e15759';
      ctx.fillRect((t / this.durationMs()) * W, H - ((i + 0.5) / n) * H, 1.6, 1.6);
    }
  }
}
