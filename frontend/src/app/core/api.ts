import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface SimEvent {
  start: number; end: number; type: 'CUE' | 'THREAT' | 'TASK' | 'SLEEP';
  concept: string | null; value: number; goals: string[]; rewardConcepts: string[];
}
export interface Scenario {
  id: string; name: string; category: string; description: string;
  setpoints: Record<string, number>; threatSensitivity: number; defaultDurationSec: number;
  events: SimEvent[]; expectations: string[]; traits: Record<string, number>;
}
export interface Region { id: string; name: string; function: string; inhibitoryOutput: boolean; x: number; y: number; }
export interface Connectome { regions: Region[]; weights: number[][]; delaysMs: number[][]; }
export interface ThoughtEvent { start: number; end: number; concept: string; category: string; valence: number; source: string; }
export type Metrics = Record<string, number | null>;

export interface SimulationResult {
  scenario: Scenario; seed: number; durationSec: number; time: number[];
  neuromodulators: Record<string, number[]>; effects: Record<string, number[]>;
  regions: Record<string, number[]>; bold: Record<string, number[]>;
  bandPower: Record<string, Record<string, number>>; peakFrequencyHz: Record<string, number>;
  meanRegionActivity: Record<string, number>; functionalConnectivity: number[][]; regionIds: string[];
  conceptActivity: Record<string, number[]>; thoughts: ThoughtEvent[]; threat: number[];
  workingMemoryLoad: number[]; workingMemoryCapacity: number[]; finalWorkingMemory: string[];
  metrics: Metrics;
}
export interface Passage { rank: number; docId: string; docTitle: string; section: string; text: string; score: number; }
export interface Answer { answer: string; sources: Passage[]; mode: 'ollama' | 'claude' | 'offline'; model: string | null; note: string | null; }
export interface ExperimentDesign {
  hypothesis: string; scenarioId: string; settings: { name: string; level: number }[]; durationSec: number;
  controlScenarioId: string; predictions: string[]; rationale: string;
}
export interface DesignResponse { design: ExperimentDesign; mode: string; model: string | null; note: string | null; sources: Passage[]; }
export type Effects = Record<string, number>;

@Injectable({ providedIn: 'root' })
export class Api {
  private http = inject(HttpClient);

  scenarios(): Observable<Scenario[]> { return this.http.get<Scenario[]>('/api/scenarios'); }
  connectome(): Observable<Connectome> { return this.http.get<Connectome>('/api/connectome'); }
  effects(levels: Record<string, number>): Observable<Effects> { return this.http.post<Effects>('/api/effects', levels); }
  simulate(scenarioId: string, durationSec: number, seed: number, overrides: Record<string, number>): Observable<SimulationResult> {
    return this.http.post<SimulationResult>('/api/simulate', { scenarioId, durationSec, seed, overrides });
  }
  compare(scenarioIds: string[], durationSec: number, seed: number): Observable<{ scenarios: Record<string, { name: string; metrics: Metrics; expectations: string[] }> }> {
    return this.http.post<any>('/api/compare', { scenarioIds, durationSec, seed });
  }
  experiment<T = any>(name: 'fear' | 'bandit' | 'perception' | 'column' | 'decision', body: unknown = {}): Observable<T> {
    return this.http.post<T>(`/api/experiments/${name}`, body);
  }
  ask(question: string, simulation: { scenarioName: string; metrics: Metrics; overrides?: Record<string, number> } | null): Observable<Answer> {
    return this.http.post<Answer>('/api/ai/ask', { question, simulation });
  }
  design(question: string): Observable<DesignResponse> { return this.http.post<DesignResponse>('/api/ai/design', { question }); }
  aiStatus(): Observable<Record<string, unknown>> { return this.http.get<Record<string, unknown>>('/api/ai/status'); }
}
