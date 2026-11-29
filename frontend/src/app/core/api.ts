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

// ---------- Persona Lab ----------
export interface PersonaSummary { id: string; name: string; age: number; occupation: string; bio: string; people: number; places: number; memories: number; scenes: string[]; }
export interface PersonaPerson { id: string; name: string; relation: string; valence: number; closeness: number; note?: string; }
export interface PersonaPlace { id: string; name: string; kind: string; valence: number; note?: string; }
export interface PersonaMemory { id: string; title: string; age: number; valence: number; intensity: number; people: string[]; place: string | null; season: string; weather: string; timeOfDay: string; cues: string[]; concepts: string[]; }
export interface Scene {
  location: string | null; people: string[]; season: string; weather: string; temperatureC: number; hour: number;
  hoursSinceMeal: number; food: string | null; noise: number; activity: string; sleepHours: number; caffeine: boolean;
  events?: { t: number; duration: number; type: string; concept: string; strength: number }[];
}
export interface Persona {
  id: string; name: string; age: number; occupation: string; home: string; bio: string;
  personality: Record<string, number>; sensitivities: Record<string, number>; sleepNeedHours: number; workGoals: string[];
  concepts: { name: string; category: string; valence: number; selfRelevance: number }[];
  people: PersonaPerson[]; places: PersonaPlace[]; foods: { name: string; liking: number }[]; memories: PersonaMemory[];
  links: unknown[]; scenes: { name: string; description: string; scene: Scene }[];
}
export interface MemorySurfaced { title: string; times: number; seconds: number; firstAtSec: number; valence: number; triggers: string[]; source: string; }
export interface Theme { name: string; category: string; share: number; valence: number; }
export interface Factor { label: string; detail: string; deltas: Record<string, number>; }
export interface PersonaRun extends SimulationResult {
  persona: { id: string; name: string }; sceneUsed: Scene; sceneDescription: string; factors: Factor[];
  setpoints: Record<string, number>; daylight: number; memoriesSurfaced: MemorySurfaced[]; themes: Theme[];
  peopleOnMind: Theme[]; warnings: string[]; conceptCount: number;
}
export interface PersonaCompare { labelA: string; labelB: string; a: PersonaRun; b: PersonaRun; delta: Record<string, number>;
  memoriesOnlyInA: string[]; memoriesOnlyInB: string[]; memoriesInBoth: string[]; }
export interface PersonaValidation { valid: boolean; errors: string[]; warnings: string[]; summary?: PersonaSummary; }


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
  ask(question: string, simulation: Record<string, unknown> | null): Observable<Answer> {
    return this.http.post<Answer>('/api/ai/ask', { question, simulation });
  }
  design(question: string): Observable<DesignResponse> { return this.http.post<DesignResponse>('/api/ai/design', { question }); }
  aiStatus(): Observable<Record<string, unknown>> { return this.http.get<Record<string, unknown>>('/api/ai/status'); }

  personas(): Observable<PersonaSummary[]> { return this.http.get<PersonaSummary[]>('/api/personas'); }
  persona(id: string): Observable<Persona> { return this.http.get<Persona>(`/api/personas/${id}`); }
  simulatePersona(who: { personaId?: string; persona?: Persona }, scene: Scene, durationSec: number, seed: number): Observable<PersonaRun> {
    return this.http.post<PersonaRun>('/api/personas/simulate', { ...who, scene, durationSec, seed });
  }
  comparePersona(who: { personaId?: string; persona?: Persona }, sceneA: Scene, sceneB: Scene, labelA: string, labelB: string, durationSec: number, seed: number): Observable<PersonaCompare> {
    return this.http.post<PersonaCompare>('/api/personas/compare', { ...who, sceneA, sceneB, labelA, labelB, durationSec, seed });
  }
  validatePersona(persona: unknown): Observable<PersonaValidation> { return this.http.post<PersonaValidation>('/api/personas/validate', { persona }); }
}
