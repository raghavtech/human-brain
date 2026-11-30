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
export interface Answer { answer: string; sources: Passage[]; mode: 'ollama' | 'claude' | 'offline' | 'template'; model: string | null; note: string | null; }
export interface ExperimentDesign {
  hypothesis: string; scenarioId: string; settings: { name: string; level: number }[]; durationSec: number;
  controlScenarioId: string; predictions: string[]; rationale: string;
}
export interface DesignResponse { design: ExperimentDesign; mode: string; model: string | null; note: string | null; sources: Passage[]; }
export type Effects = Record<string, number>;

// ---------- Persona Lab ----------
export interface PersonaSummary { id: string; name: string; age: number; occupation: string; bio: string; people: number; places: number; memories: number; scenes: string[]; days?: string[];
  saved?: boolean; baseId?: string; note?: string; createdAt?: string; }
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
  days?: DayPlan[];
}
export interface DaySegment { label: string; durationSec: number; scene: Scene; }
export interface DayPlan { name: string; description: string; segments: DaySegment[]; }
export interface SegmentSummary { label: string; start: number; end: number; sceneDescription: string; hour: number;
  positiveShare: number; negativeShare: number; memoryShare: number; themes: Theme[]; memories: MemorySurfaced[];
  chemistry: Record<string, number>; factors: string[]; }
export interface DayRun extends SimulationResult { runId?: number; persona: { id: string; name: string }; dayName: string;
  segments: SegmentSummary[]; themes: Theme[]; learnedLinksUsed: number; learnedLinksStatus: string; }
export interface HistoryRun { id: number; kind: 'scene' | 'compare' | 'day' | 'what-if'; personaId: string; personaName: string; title: string;
  summary: any; createdAt: string; narrations: number; }
export interface HistoryDetail extends Omit<HistoryRun, 'narrations'> { request: any; narrations: { id: number; part: string | null; text: string; model: string; createdAt: string }[]; }
export interface LifeEvent { text: string; kind: string; hour: number | null; after: string | null; durationMin: number | null;
  intensity: number | null; valence: number | null; person: string | null; food: string | null; scope: string; label: string;
  target?: string | null; change?: PartChange | null; }
export interface PartChange { hour: number | null; addPeople: string[] | null; removePeople: string[] | null; alone: boolean | null;
  location: string | null; food: string | null; weather: string | null; activity: string | null; outcome: number | null; }
export interface SegmentDiff { label: string; was?: string; added: boolean; cancelled?: boolean; changed?: boolean; beforeChange: boolean; beforePositive?: number; beforeNegative?: number; afterPositive?: number; afterNegative?: number; positiveShare?: number; negativeShare?: number;
  memoryShare?: number; noise?: number; chemistry?: Record<string, number>; newThemes?: string[]; goneThemes?: string[]; }
export interface WhatIf { events: LifeEvent[]; notes: string[]; addedParts: string[]; handEdited: string[]; baseline: DayRun; modified: DayRun;
  modifiedDay: DayPlan; modifiedPersona: Persona; diffs: SegmentDiff[]; runId?: number; }
export interface LearnedLink { a: string; b: string; similarity: number; weight: number; }
export interface NarrationThought { concept: string; category: string; seconds: number; source?: string; }
export interface MemorySurfaced { title: string; times: number; seconds: number; firstAtSec: number; valence: number; triggers: string[]; source: string; }
export interface Theme { name: string; category: string; share: number; valence: number; }
export interface Factor { label: string; detail: string; deltas: Record<string, number>; }
export interface PersonaRun extends SimulationResult {
  runId?: number;
  persona: { id: string; name: string }; sceneUsed: Scene; sceneDescription: string; factors: Factor[];
  setpoints: Record<string, number>; daylight: number; memoriesSurfaced: MemorySurfaced[]; themes: Theme[];
  peopleOnMind: Theme[]; warnings: string[]; conceptCount: number; learnedLinksUsed: number; learnedLinksStatus: string;
}
export interface PersonaCompare { runId?: number; labelA: string; labelB: string; a: PersonaRun; b: PersonaRun; delta: Record<string, number>;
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

  history(personaId?: string, limit = 40): Observable<HistoryRun[]> {
    return this.http.get<HistoryRun[]>('/api/history', { params: { ...(personaId ? { personaId } : {}), limit } });
  }
  historyRun(id: number): Observable<HistoryDetail> { return this.http.get<HistoryDetail>(`/api/history/${id}`); }
  deleteRun(id: number): Observable<unknown> { return this.http.delete(`/api/history/${id}`); }
  savePersona(persona: Persona, baseId: string | null, note: string): Observable<PersonaSummary> {
    return this.http.post<PersonaSummary>('/api/personas/saved', { persona, baseId, note });
  }
  deleteSaved(id: string): Observable<unknown> { return this.http.delete(`/api/personas/saved/${id}`); }
  personas(): Observable<PersonaSummary[]> { return this.http.get<PersonaSummary[]>('/api/personas'); }
  persona(id: string): Observable<Persona> { return this.http.get<Persona>(`/api/personas/${id}`); }
  simulatePersona(who: { personaId?: string; persona?: Persona }, scene: Scene, durationSec: number, seed: number, learnedLinks = false, record = true): Observable<PersonaRun> {
    return this.http.post<PersonaRun>('/api/personas/simulate' + (record ? '' : '?record=false'), { ...who, scene, durationSec, seed, learnedLinks });
  }
  comparePersona(who: { personaId?: string; persona?: Persona }, sceneA: Scene, sceneB: Scene, labelA: string, labelB: string, durationSec: number, seed: number, learnedLinks = false, record = true): Observable<PersonaCompare> {
    return this.http.post<PersonaCompare>('/api/personas/compare' + (record ? '' : '?record=false'), { ...who, sceneA, sceneB, labelA, labelB, durationSec, seed, learnedLinks });
  }
  dayPersona(who: { personaId?: string; persona?: Persona }, day: DayPlan, seed: number, learnedLinks = false, record = true): Observable<DayRun> {
    return this.http.post<DayRun>('/api/personas/day' + (record ? '' : '?record=false'), { ...who, day, seed, learnedLinks });
  }
  parseEvents(who: { personaId?: string; persona?: Persona }, day: DayPlan, text: string, hour: number | null, after: string | null): Observable<{ events: LifeEvent[]; notes: string[] }> {
    return this.http.post<{ events: LifeEvent[]; notes: string[] }>('/api/personas/parse-events', { ...who, day, text, hour, after });
  }
  whatIf(who: { personaId?: string; persona?: Persona }, day: DayPlan, req: { text?: string; events?: LifeEvent[]; hour?: number | null; after?: string | null; baseDay?: DayPlan },
         seed: number, learnedLinks = false, record = true): Observable<WhatIf> {
    return this.http.post<WhatIf>('/api/personas/what-if' + (record ? '' : '?record=false'), { ...who, day, ...req, seed, learnedLinks });
  }
  narrate(req: { personaName: string; bio: string; scene: string; thoughts: NarrationThought[]; memories: { title: string; triggers: string[] }[]; facts: string[] },
          runId?: number, part?: string): Observable<Answer> {
    const q = runId ? `?runId=${runId}&part=${encodeURIComponent(part ?? 'whole')}` : '';
    return this.http.post<Answer>('/api/personas/narrate' + q, req);
  }
  learnedLinks(id: string): Observable<{ status: string; links: LearnedLink[] }> {
    return this.http.get<{ status: string; links: LearnedLink[] }>(`/api/personas/${id}/learned-links`);
  }
  validatePersona(persona: unknown): Observable<PersonaValidation> { return this.http.post<PersonaValidation>('/api/personas/validate', { persona }); }
}
