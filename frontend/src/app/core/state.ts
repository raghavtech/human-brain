import { Injectable, signal } from '@angular/core';
import { SimulationResult } from './api';

/** Shared app state: the most recent simulation (so the AI tab can discuss it) and navigation. */
@Injectable({ providedIn: 'root' })
export class AppState {
  readonly lastRun = signal<SimulationResult | null>(null);
  readonly lastOverrides = signal<Record<string, number>>({});
  readonly tab = signal<'persona' | 'simulate' | 'compare' | 'experiments' | 'ask' | 'blueprint'>('persona');
  readonly pendingQuestion = signal<string | null>(null);
  /** What the AI tab should discuss: the most recent run from any page. */
  readonly aiContext = signal<{ label: string; payload: Record<string, unknown> } | null>(null);
}

/** Human-readable metric metadata, shared across pages. */
export const METRICS: { key: string; label: string; fmt: 'pct' | 'num' | 'sec' | 'hz'; hint: string }[] = [
  { key: 'thoughtsPerMinute', label: 'Thoughts / min', fmt: 'num', hint: 'Conscious content switches per minute' },
  { key: 'meanDwellSec', label: 'Dwell per thought', fmt: 'sec', hint: 'How long a thought stays in the workspace' },
  { key: 'distinctThoughts', label: 'Distinct thoughts', fmt: 'num', hint: 'Different concepts visited' },
  { key: 'transitionEntropyBits', label: 'Transition entropy', fmt: 'num', hint: 'Unpredictability of the next thought (bits)' },
  { key: 'ruminationIndex', label: 'Rumination', fmt: 'pct', hint: 'Time spent on negative content (valence < −0.3)' },
  { key: 'positiveFraction', label: 'Positive thought', fmt: 'pct', hint: 'Time spent on positive content (valence > 0.3)' },
  { key: 'blankFraction', label: 'Lapses', fmt: 'pct', hint: 'Time with no conscious content' },
  { key: 'goalFocus', label: 'Goal focus', fmt: 'pct', hint: 'Share of task time on goal concepts' },
  { key: 'meanWorkingMemoryCapacity', label: 'WM capacity', fmt: 'num', hint: 'Working-memory slots (healthy ≈ 4)' },
  { key: 'mindWanderingCaughtPerMin', label: 'Wandering noticed', fmt: 'num', hint: 'Mind-wandering episodes noticed per minute (meta-awareness)' },
  { key: 'memoryProbeAccuracy', label: 'Memory probe', fmt: 'pct', hint: 'Cued recall of 12 new paired associates' },
  { key: 'mean_cortisol', label: 'Cortisol', fmt: 'num', hint: 'Mean level (1 = baseline)' },
  { key: 'mean_norepinephrine', label: 'Norepinephrine', fmt: 'num', hint: 'Mean level (1 = baseline)' },
  { key: 'mean_dopamine', label: 'Dopamine', fmt: 'num', hint: 'Mean tonic level (1 = baseline)' },
  { key: 'dmnMinusPfc', label: 'DMN − PFC', fmt: 'num', hint: '> 0: internally directed; < 0: task-positive' },
  { key: 'amygdalaActivity', label: 'Amygdala', fmt: 'num', hint: 'Mean neural-mass activity' },
  { key: 'neuralComplexityLZ', label: 'Neural complexity', fmt: 'num', hint: 'Lempel–Ziv complexity of cortical signal' },
  { key: 'dominantCorticalFrequencyHz', label: 'Cortical rhythm', fmt: 'hz', hint: 'Spectral peak of cortical activity' },
  { key: 'globalSynchrony', label: 'Synchrony', fmt: 'num', hint: 'Kuramoto order parameter across regions' },
];

export function fmtMetric(v: number | null | undefined, fmt: string): string {
  if (v === null || v === undefined || Number.isNaN(v)) return '—';
  switch (fmt) {
    case 'pct': return `${Math.round(v * 100)}%`;
    case 'sec': return `${v.toFixed(2)} s`;
    case 'hz': return `${v.toFixed(1)} Hz`;
    default: return Math.abs(v) >= 10 ? v.toFixed(0) : v.toFixed(2);
  }
}

export const NEUROMODULATORS: { key: string; label: string; min: number; max: number; step: number; base: number; hint: string }[] = [
  { key: 'dopamine', label: 'Dopamine', min: 0.2, max: 2.5, step: 0.05, base: 1, hint: 'Reward, motivation, PFC gating' },
  { key: 'serotonin', label: 'Serotonin', min: 0.2, max: 2, step: 0.05, base: 1, hint: 'Mood bias, flexibility, patience' },
  { key: 'norepinephrine', label: 'Norepinephrine', min: 0.3, max: 3, step: 0.05, base: 1, hint: 'Arousal, gain, vigilance' },
  { key: 'acetylcholine', label: 'Acetylcholine', min: 0.3, max: 2.5, step: 0.05, base: 1, hint: 'Attention, sensory precision' },
  { key: 'cortisol', label: 'Cortisol', min: 0.3, max: 3.5, step: 0.05, base: 1, hint: 'Stress hormone (HPA axis)' },
  { key: 'adenosine', label: 'Adenosine', min: 0, max: 1, step: 0.01, base: 0.2, hint: 'Sleep pressure (0–1)' },
  { key: 'gabaTone', label: 'GABA tone', min: 0.5, max: 2.5, step: 0.05, base: 1, hint: 'Global inhibition (alcohol ↑)' },
  { key: 'glutamateTone', label: 'Glutamate tone', min: 0.4, max: 1.5, step: 0.05, base: 1, hint: 'Global excitation' },
  { key: 'ht2aAgonism', label: '5-HT2A agonism', min: 0, max: 2, step: 0.05, base: 0, hint: 'Psychedelic receptor action' },
];

/** Categorical palette (colour-blind-aware ordering). */
export const PALETTE = ['#4e79a7', '#f28e2b', '#59a14f', '#e15759', '#76b7b2', '#edc948', '#b07aa1', '#ff9da7', '#9c755f', '#bab0ac'];

/** Diverging valence colour: negative → red, neutral → grey, positive → blue/teal. */
export function valenceColor(v: number): string {
  const t = Math.max(-1, Math.min(1, v));
  if (t < 0) return mix('#9aa3ad', '#d1495b', -t);
  return mix('#9aa3ad', '#2a9d8f', t);
}
function mix(a: string, b: string, t: number): string {
  const pa = [1, 3, 5].map(i => parseInt(a.slice(i, i + 2), 16)), pb = [1, 3, 5].map(i => parseInt(b.slice(i, i + 2), 16));
  return '#' + pa.map((x, i) => Math.round(x + (pb[i] - x) * t).toString(16).padStart(2, '0')).join('');
}
