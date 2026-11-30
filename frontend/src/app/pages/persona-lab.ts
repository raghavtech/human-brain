import { Component, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { Answer, Api, DayPlan, DayRun, HistoryDetail, HistoryRun, LearnedLink, LifeEvent, Persona, SegmentDiff, WhatIf, PersonaCompare, PersonaRun, PersonaSummary, Scene, ThoughtEvent } from '../core/api';
import { AppState, PALETTE, fmtMetric, valenceColor } from '../core/state';
import { ThoughtTimeline } from '../charts/thought-timeline';
import { LineChart, Series } from '../charts/line-chart';

const SEASONS = ['spring', 'summer', 'autumn', 'winter'];
const WEATHER: { id: string; icon: string }[] = [
  { id: 'sunny', icon: '☀' }, { id: 'cloudy', icon: '☁' }, { id: 'rain', icon: '☂' },
  { id: 'storm', icon: '⚡' }, { id: 'snow', icon: '❄' }, { id: 'fog', icon: '≋' },
];
const ACTIVITIES = ['rest', 'work', 'social', 'exercise', 'commute', 'meditate'];
const CATEGORY: Record<string, { label: string; color: string }> = {
  person: { label: 'person', color: '#4e79a7' }, place: { label: 'place', color: '#59a14f' },
  memory: { label: 'memory', color: '#b07aa1' }, food: { label: 'food', color: '#f28e2b' },
  body: { label: 'body', color: '#e15759' }, environment: { label: 'surroundings', color: '#76b7b2' },
  season: { label: 'season', color: '#76b7b2' }, work: { label: 'work', color: '#9c755f' },
  worry: { label: 'worry', color: '#d1495b' }, hope: { label: 'hope', color: '#edc948' },
  pleasure: { label: 'pleasure', color: '#edc948' }, self: { label: 'self', color: '#bab0ac' }, topic: { label: 'topic', color: '#bab0ac' },
};
const PMETRICS: { key: string; better?: 'up' | 'down'; label: string; fmt: string; hint: string }[] = [
  { key: 'positiveFraction', better: 'up', label: 'Positive thought', fmt: 'pct', hint: 'Time on content with valence above +0.3' },
  { key: 'ruminationIndex', better: 'down', label: 'Rumination', fmt: 'pct', hint: 'Time on content with valence below −0.3' },
  { key: 'memoryShare', label: 'In memories', fmt: 'pct', hint: 'Share of conscious time spent in autobiographical memories' },
  { key: 'peopleShare', label: 'On people', fmt: 'pct', hint: 'Share of conscious time thinking about people' },
  { key: 'goalFocus', better: 'up', label: 'Goal focus', fmt: 'pct', hint: 'Share of task time on the task (work / meditate)' },
  { key: 'thoughtsPerMinute', label: 'Thoughts / min', fmt: 'num', hint: 'How often conscious content changes' },
  { key: 'meanDwellSec', label: 'Dwell per thought', fmt: 'sec', hint: 'How long a thought holds' },
  { key: 'blankFraction', better: 'down', label: 'Lapses', fmt: 'pct', hint: 'Time with no conscious content' },
  { key: 'mindWanderingCaughtPerMin', better: 'up', label: 'Wandering noticed', fmt: 'num', hint: 'Mind-wandering episodes noticed per minute' },
  { key: 'mean_serotonin', better: 'up', label: 'Serotonin', fmt: 'num', hint: 'Mean level (1 = typical)' },
  { key: 'mean_norepinephrine', better: 'down', label: 'Noradrenaline', fmt: 'num', hint: 'Mean arousal chemical (1 = typical)' },
  { key: 'mean_cortisol', better: 'down', label: 'Cortisol', fmt: 'num', hint: 'Mean stress hormone (1 = typical)' },
];
type Mode = 'single' | 'compare' | 'day';
type Target = 'A' | 'B' | number;     // a number = index of a part of the day

const blankScene = (): Scene => ({ location: null, people: [], season: 'spring', weather: 'cloudy', temperatureC: 20, hour: 15,
  hoursSinceMeal: 2, food: null, noise: 0.2, activity: 'rest', sleepHours: 8, caffeine: false });

@Component({
  selector: 'page-persona-lab',
  imports: [DecimalPipe, ThoughtTimeline, LineChart],
  template: `
  <div class="lab">
    <!-- ================= persona ================= -->
    <aside class="panel who">
      <h3>1 · Choose a person</h3>
      <div class="pick">
        @for (p of builtins(); track p.id) {
          <button class="person-card" [class.on]="selectedId() === p.id" (click)="choose(p.id)">
            @if (avatar(p.id); as src) { <img class="avatar face" [src]="src" alt="" /> } @else { <span class="avatar">{{ initials(p.name) }}</span> }
            <span><b>{{ p.name }}</b><small>{{ p.age }} · {{ p.occupation }}</small></span>
          </button>
        }
        @if (savedPersonas().length) {
          <div class="lbl saved-lbl">Saved versions</div>
          @for (p of savedPersonas(); track p.id) {
            <div class="saved-row">
              <button class="person-card" [class.on]="selectedId() === p.id" (click)="choose(p.id)">
                @if (avatar(p.id, p.baseId); as src) { <span class="face-wrap"><img class="avatar face" [src]="src" alt="" /><i class="saved-badge" title="Saved version">✓</i></span> }
                @else { <span class="avatar saved">{{ initials(p.name) }}</span> }
                <span><b>{{ p.name }}</b><small>{{ p.note || 'saved version' }}</small></span>
              </button>
              <button class="x" (click)="deleteSaved(p)" title="Delete this saved version">×</button>
            </div>
          }
        }
        @if (custom()) {
          <button class="person-card" [class.on]="selectedId() === 'custom'" (click)="selectCustom()">
            <span class="avatar custom">{{ initials(custom()!.name) }}</span>
            <span><b>{{ custom()!.name }}</b><small>custom persona</small></span>
          </button>
        }
      </div>
      <div class="custom-row">
        <label class="file">Load persona JSON<input type="file" accept=".json,application/json" (change)="loadFile($event)" /></label>
        <button class="link" (click)="download()" [disabled]="!persona()">Download as template</button>
      </div>
      @if (customErrors().length) { <div class="error">@for (e of customErrors(); track e) { <div>{{ e }}</div> }</div> }

      @if (persona(); as p) {
        <div class="profile">
          @if (avatar(selectedId(), selectedBaseId()); as src) { <img class="portrait" [src]="src" [alt]="'Illustrated portrait of ' + p.name" /> }
          @else { <span class="portrait initials">{{ initials(p.name) }}</span> }
          <div><b>{{ p.name }}</b><small>{{ p.age }} · {{ p.occupation }}</small>@if (selectedBaseId()) { <small class="saved-tag">saved version</small> }</div>
        </div>
        <p class="bio">{{ p.bio }}</p>
        <div class="traits">
          @for (t of traitRows(); track t.k) {
            <div class="trait"><span>{{ t.label }}</span><div class="bar"><div [style.width.%]="t.v * 100"></div></div><b>{{ t.v | number: '1.2-2' }}</b></div>
          }
        </div>
        <details open><summary>People ({{ p.people.length }})</summary>
          <ul class="mini">@for (x of p.people; track x.id) { <li><span class="dot" [style.background]="vc(x.valence)"></span>{{ x.name }} <small>{{ x.relation }}</small></li> }</ul>
        </details>
        <details><summary>Places ({{ p.places.length }})</summary>
          <ul class="mini">@for (x of p.places; track x.id) { <li><span class="dot" [style.background]="vc(x.valence)"></span>{{ x.name }}</li> }</ul>
        </details>
        <details><summary>Memories ({{ p.memories.length }})</summary>
          <ul class="mini">@for (m of p.memories; track m.id) { <li><span class="dot" [style.background]="vc(m.valence)"></span>{{ m.title }} <small>age {{ m.age }}</small></li> }</ul>
        </details>
        @if (selectedId() !== 'custom') {
          <details (toggle)="loadLearned()"><summary>Learned associations{{ learned() ? ' (' + learned()!.length + ')' : '' }}</summary>
            <p class="note">Pairs the local embedding model found unusually similar for {{ firstName() }}, added to the hand-written links when “Learned associations” is on.</p>
            @if (learnedStatus()) { <p class="muted small">{{ learnedStatus() }}</p> }
            <ul class="mini">@for (l of learned() ?? []; track l.a + l.b) { <li>{{ l.a }} <span class="muted">↔</span> {{ l.b }} <small>{{ l.similarity | number: '1.2-2' }}</small></li> }</ul>
          </details>
        }
        <details class="history" [open]="history().length > 0"><summary>History ({{ history().length }})</summary>
          <p class="note">Every run is kept in the local database (backend/data/neurosim.db). Click one to replay it: the same seeds give the same result.</p>
          @for (h of history(); track h.id) {
            <div class="hist-row" [class.on]="openRunId() === h.id">
              <button class="hist" (click)="replay(h)" [disabled]="loading() || whatIfLoading()">
                <span class="hist-top"><span class="kind" [attr.data-k]="h.kind">{{ kindLabel(h.kind) }}</span><small>{{ ago(h.createdAt) }}</small></span>
                <span class="hist-title">{{ h.title }}</span>
                <small class="muted">{{ histLine(h) }}{{ h.narrations ? ' · ✎ ' + h.narrations : '' }}</small>
              </button>
              <button class="x" (click)="deleteRun(h)" title="Delete from history">×</button>
            </div>
          }
        </details>
        @if (storedNarrations().length) {
          <details open><summary>Saved narrations for this run</summary>
            @for (n of storedNarrations(); track n.id) { <div class="monologue small"><p>{{ n.text }}</p><div class="mono-cap">{{ n.part === 'whole' || !n.part ? 'Whole run' : n.part }} · {{ n.model }}</div></div> }
          </details>
        }
        <p class="note">Fictional person. Results show plausible thought dynamics under known mechanisms, not predictions about anyone real.</p>
      }
    </aside>

    <!-- ================= scene / day editor ================= -->
    <section class="main">
      <div class="panel scene">
        <div class="head-row">
          <h3>2 · Set their world</h3>
          <div class="seg modes">
            <button [class.on]="mode() === 'single'" (click)="setMode('single')">One scene</button>
            <button [class.on]="mode() === 'compare'" (click)="setMode('compare')">Compare two scenes</button>
            <button [class.on]="mode() === 'day'" (click)="setMode('day')" [disabled]="!persona()?.days?.length">A day in the life</button>
          </div>
        </div>
        @if (persona(); as p) {
          @if (mode() === 'compare') {
            <div class="targets">
              <span class="lbl">Editing</span>
              <div class="ab"><button [class.on]="target() === 'A'" (click)="target.set('A')">Scene A</button><button [class.on]="target() === 'B'" (click)="target.set('B')">Scene B</button></div>
              <button class="link" (click)="copyAtoB()">Copy A → B, then change one thing</button>
            </div>
          }
          @if (mode() === 'day') {
            <div class="day-head">
              <select (change)="pickDay(+$any($event.target).value)">
                @for (d of p.days ?? []; track d.name; let i = $index) { <option [value]="i" [selected]="dayIndex() === i">{{ d.name }}</option> }
              </select>
              <span class="muted small">{{ day()?.description }} Each part samples {{ day()?.segments?.[0]?.durationSec ?? 30 }} s of thought; chemistry carries over between parts, clearing with the hours in between.</span>
            </div>
            <div class="parts">
              @for (s of day()?.segments ?? []; track $index; let i = $index) {
                <div class="part-wrap">
                  <button class="part" [class.on]="target() === i" [class.edited]="editedParts().includes(s.label)" (click)="target.set(i)">
                    <b>{{ s.label }}@if (editedParts().includes(s.label)) { <span class="edit-dot" title="Edited by hand">●</span> }</b>
                    <small>{{ placeName(s.scene.location) }} · {{ s.scene.activity }} · {{ s.scene.weather }}</small>
                  </button>
                  <button class="part-x" (click)="cancelPart(s.label)" [disabled]="whatIfLoading()" title="Remove this part of the day and compare">×</button>
                </div>
              }
            </div>
            @if (editedParts().length) {
              <div class="edited-bar">
                <span>You've edited {{ editedParts().length }} part{{ editedParts().length > 1 ? 's' : '' }} of this day by hand.</span>
                <button class="primary" (click)="compareEdits()" [disabled]="whatIfLoading()">{{ whatIfLoading() ? 'Running both days…' : 'Compare with the original day' }}</button>
                <button class="link" (click)="resetDay()">Reset to the original</button>
              </div>
            }
            <div class="addbox">
              <div class="add-title">＋ Add, remove or change something in {{ firstName() }}'s day or life</div>
              <input class="add-input" [value]="addText()" (input)="addText.set($any($event.target).value)" (keydown.enter)="addToDay()"
                     placeholder="Type what happens, e.g. “a 1 hr cardio at 6pm; a call from an old friend after dinner; missed breakfast”" />
              <div class="chips add-examples">
                <span class="lbl">Try</span>
                @for (x of examples(); track x) { <button class="chip" (click)="addExample(x)">{{ x }}</button> }
              </div>
              <div class="add-row">
                <span class="lbl">When</span>
                <div class="seg">
                  <button [class.on]="placeMode() === 'auto'" (click)="placeMode.set('auto')" title="Use the time in the text, or the usual time (dinner 19:00, coffee on waking)">From the text</button>
                  <button [class.on]="placeMode() === 'time'" (click)="placeMode.set('time')">At a time</button>
                  <button [class.on]="placeMode() === 'after'" (click)="placeMode.set('after')">After a part of the day</button>
                </div>
                @if (placeMode() === 'time') { <input type="time" class="time-in" [value]="placeTime()" (input)="placeTime.set($any($event.target).value)" /> }
                @if (placeMode() === 'after') {
                  <select (change)="placeAfter.set($any($event.target).value)">
                    @for (s of day()?.segments ?? []; track $index) { <option [value]="s.label" [selected]="placeAfter() === s.label">{{ s.label }}</option> }
                  </select>
                }
                <button class="primary" (click)="addToDay()" [disabled]="whatIfLoading() || !addText().trim()">{{ whatIfLoading() ? 'Running both days…' : '＋ Add and compare' }}</button>
              </div>
              <div class="muted small"><b>Add:</b> exercise, walks, meals, missed meals, coffee (or none), calls, visits, naps, good or bad news, life events (“lost his job”).
                <b>Remove:</b> “football is cancelled”, or × on a part. <b>Change:</b> who's there (“Sam can't make dinner”, “dinner alone”, “Priya joins”), time (“move dinner to 21:00”), weather, place, food, or how it goes (“the exam goes badly”).
                “When” applies to additions only. Wording the rules don't recognise goes to the local model. Separate several with “;”.</div>
            </div>
          } @else {
            <div class="presets">
              <span class="lbl">Presets</span>
              @for (s of p.scenes; track s.name) { <button class="chip" (click)="applyPreset(s.scene, s.name)" [title]="s.description">{{ s.name }}</button> }
            </div>
          }

          <div class="editing-label">{{ editingLabel() }}</div>
          <div class="grid">
            <label class="f">Where
              <select (change)="patch({ location: $any($event.target).value || null })">
                <option value="" [selected]="!scene().location">Unspecified</option>
                @for (pl of p.places; track pl.id) { <option [value]="pl.id" [selected]="scene().location === pl.id">{{ pl.name }}</option> }
              </select>
            </label>
            <label class="f">Eating / smelling
              <select (change)="patch({ food: $any($event.target).value || null })">
                <option value="" [selected]="!scene().food">Nothing</option>
                @for (fd of p.foods; track fd.name) { <option [value]="fd.name" [selected]="scene().food === fd.name">{{ fd.name }}</option> }
              </select>
            </label>
            <div class="f wide">Who's there
              <div class="chips">
                @for (x of p.people; track x.id) { <button class="chip" [class.on]="scene().people.includes(x.id)" (click)="togglePerson(x.id)">{{ x.name }}</button> }
              </div>
            </div>
            <div class="f">Season
              <div class="seg">@for (s of seasons; track s) { <button [class.on]="scene().season === s" (click)="patch({ season: s })">{{ s }}</button> }</div>
            </div>
            <div class="f">Weather
              <div class="seg">@for (w of weather; track w.id) { <button [class.on]="scene().weather === w.id" (click)="patch({ weather: w.id })" [title]="w.id">{{ w.icon }} {{ w.id }}</button> }</div>
            </div>
            <div class="f wide">Activity
              <div class="seg">@for (a of activities; track a) { <button [class.on]="scene().activity === a" (click)="patch({ activity: a })">{{ a }}</button> }</div>
            </div>
            <label class="f">Time of day <b>{{ clock(scene().hour) }}</b>
              <input type="range" min="0" max="23.75" step="0.25" [value]="scene().hour" (input)="patch({ hour: +$any($event.target).value })" /></label>
            <label class="f">Temperature <b>{{ scene().temperatureC }} °C</b>
              <input type="range" min="-10" max="40" step="1" [value]="scene().temperatureC" (input)="patch({ temperatureC: +$any($event.target).value })" /></label>
            <label class="f">Hours since eating <b>{{ scene().hoursSinceMeal }} h</b>
              <input type="range" min="0" max="14" step="0.5" [value]="scene().hoursSinceMeal" (input)="patch({ hoursSinceMeal: +$any($event.target).value })" /></label>
            <label class="f">Sleep last night <b>{{ scene().sleepHours }} h</b>
              <input type="range" min="0" max="12" step="0.5" [value]="scene().sleepHours" (input)="patch({ sleepHours: +$any($event.target).value })" /></label>
            <label class="f">Noise <b>{{ scene().noise * 100 | number: '1.0-0' }}%</b>
              <input type="range" min="0" max="1" step="0.05" [value]="scene().noise" (input)="patch({ noise: +$any($event.target).value })" /></label>
            <label class="f checkf"><input type="checkbox" [checked]="scene().caffeine" (change)="patch({ caffeine: !scene().caffeine })" /> Had caffeine</label>
          </div>
          @if (scene().events?.length) { <div class="events-note">This scene also includes {{ scene().events!.length }} timed moment(s), e.g. {{ eventText(scene().events![0]) }}.</div> }
          <div class="run-row">
            @if (mode() !== 'day') {
              <label class="f dur">Duration
                <select (change)="duration.set(+$any($event.target).value)">
                  @for (d of [30, 60, 90, 120]; track d) { <option [value]="d" [selected]="duration() === d">{{ d }} s</option> }
                </select>
              </label>
            }
            <label class="f checkf" title="Add associations learned by the local embedding model to the hand-written links">
              <input type="checkbox" [checked]="useLearned()" (change)="useLearned.set(!useLearned())" [disabled]="selectedId() === 'custom'" /> Learned associations</label>
            <button class="primary" (click)="run()" [disabled]="loading()">{{ loading() ? 'Thinking…' : runLabel() }}</button>
            @if (error()) { <span class="error">{{ error() }}</span> }
          </div>
        }
      </div>

      <!-- ================= single result ================= -->
      @if (mode() === 'single' && result(); as r) {
        <div class="panel">
          <div class="head-row">
            <div><h3>3 · What {{ firstName() }} thinks</h3><div class="scene-desc">{{ r.sceneDescription }}@if (r.learnedLinksUsed) { · {{ r.learnedLinksUsed }} learned associations }</div></div>
            <div class="btns">
              <button (click)="narrateRun(r)" [disabled]="narrating()">{{ narrating() ? 'Writing…' : '✎ Inner monologue' }}</button>
              <button (click)="askAi()">Ask the AI why →</button>
            </div>
          </div>
          @if (narration(); as n) {
            <div class="monologue"><p>{{ n.answer }}</p>
              <div class="mono-cap">{{ n.mode === 'template' ? 'Template narration' : 'Written by ' + n.model }} from the simulated thought sequence. Illustrative, not a real person's thoughts.@if (n.note) { {{ n.note }} }</div></div>
          }
          <div class="metrics">
            @for (m of metricCards(r); track m.key) { <div class="metric" [title]="m.hint"><div class="m-label">{{ m.label }}</div><div class="m-val">{{ m.value }}</div></div> }
          </div>
          <h4>Stream of thought</h4>
          <thought-timeline [thoughts]="r.thoughts" [events]="r.scenario.events" [duration]="r.durationSec" />
          <div class="chain">
            @for (t of r.thoughts; track $index) {
              <span class="link-chip" [style.borderColor]="cat(t.category).color" [title]="t.category + ' · ' + t.source + ' · ' + (t.end - t.start).toFixed(1) + ' s'">
                <i [style.background]="cat(t.category).color"></i>{{ t.concept }}</span>
              @if (!$last) { <span class="arrow">→</span> }
            }
          </div>
          <div class="legend">@for (c of legend; track c.label) { <span><i [style.background]="c.color"></i>{{ c.label }}</span> }</div>
        </div>
        <div class="two">
          <div class="panel">
            <h4>Memories that surfaced</h4>
            @for (m of r.memoriesSurfaced; track m.title) {
              <div class="mem">
                <div class="mem-top"><span class="vbar" [style.background]="vc(m.valence)"></span><b>{{ m.title }}</b><span class="muted">{{ m.seconds | number: '1.0-1' }} s · {{ m.times }}×</span></div>
                <div class="why">
                  @if (m.triggers.length) { <span class="muted">brought back by</span> @for (t of m.triggers; track t) { <span class="trig">{{ t }}</span> } }
                  @else { <span class="muted">reached by association ({{ m.source }})</span> }
                </div>
              </div>
            } @empty { <p class="muted">No memories surfaced in this scene.</p> }
          </div>
          <div class="panel">
            <h4>What's on their mind</h4>
            @for (t of r.themes; track t.name) {
              <div class="theme"><span class="tname"><i [style.background]="cat(t.category).color"></i>{{ t.name }}</span>
                <div class="tbar"><div [style.width.%]="t.share * 100 / maxShare(r.themes)" [style.background]="vc(t.valence)"></div></div><b>{{ t.share * 100 | number: '1.0-0' }}%</b></div>
            }
          </div>
        </div>
        <div class="two">
          <div class="panel">
            <h4>How the surroundings acted</h4>
            @for (f of r.factors; track f.label) {
              <div class="factor"><b>{{ f.label }}</b><span>{{ f.detail }}</span>
                <div>@for (d of deltaList(f.deltas); track d.k) { <span class="delta" [class.up]="d.v > 0" [class.down]="d.v < 0">{{ d.k }} {{ d.v > 0 ? '+' : '' }}{{ d.v | number: '1.2-2' }}</span> }</div>
              </div>
            }
            @if (r.warnings.length) { <div class="note">@for (w of r.warnings; track w) { <div>⚠ {{ w }}</div> }</div> }
          </div>
          <div class="panel">
            <h4>Brain chemistry over the minute</h4>
            <line-chart [series]="chem(r.neuromodulators)" [x]="r.time" [height]="220" />
          </div>
        </div>
      }

      <!-- ================= comparison ================= -->
      @if (mode() === 'compare' && comparison(); as c) {
        <div class="panel">
          <h3>3 · How {{ firstName() }}'s mind changes</h3>
          <p class="diff-summary">{{ diffSummary(c) }}</p>
          <div class="cmp">
            @for (side of [{ k: 'A', r: c.a, label: c.labelA, only: c.memoriesOnlyInA }, { k: 'B', r: c.b, label: c.labelB, only: c.memoriesOnlyInB }]; track side.k) {
              <div class="side">
                <div class="side-head"><span class="badge">{{ side.k }}</span><b>{{ side.label }}</b></div>
                <div class="scene-desc">{{ side.r.sceneDescription }}</div>
                <thought-timeline [thoughts]="side.r.thoughts" [events]="side.r.scenario.events" [duration]="side.r.durationSec" />
                <div class="chain small">
                  @for (t of side.r.thoughts.slice(0, 24); track $index) {
                    <span class="link-chip" [style.borderColor]="cat(t.category).color"><i [style.background]="cat(t.category).color"></i>{{ t.concept }}</span>
                    @if (!$last) { <span class="arrow">→</span> }
                  }
                </div>
                <h4>Memories only here</h4>
                <div>@for (m of side.only; track m) { <span class="trig">{{ m }}</span> } @empty { <span class="muted">none</span> }</div>
                <h4>Top themes</h4>
                @for (t of side.r.themes.slice(0, 6); track t.name) {
                  <div class="theme"><span class="tname"><i [style.background]="cat(t.category).color"></i>{{ t.name }}</span>
                    <div class="tbar"><div [style.width.%]="t.share * 100 / maxShare(side.r.themes)" [style.background]="vc(t.valence)"></div></div><b>{{ t.share * 100 | number: '1.0-0' }}%</b></div>
                }
              </div>
            }
          </div>
          <table class="dtable">
            <thead><tr><th>Metric</th><th>A · {{ c.labelA }}</th><th>B · {{ c.labelB }}</th><th title="Green = better for wellbeing, red = worse, grey = neither">Change</th></tr></thead>
            <tbody>
              @for (m of compareRows(c); track m.key) {
                <tr><td [title]="m.hint">{{ m.label }}</td><td>{{ m.a }}</td><td>{{ m.b }}</td><td [class.good]="m.tone === 'good'" [class.bad]="m.tone === 'bad'">{{ m.dText }}</td></tr>
              }
            </tbody>
          </table>
          @if (c.memoriesInBoth.length) { <p class="muted">Memories in both scenes: {{ c.memoriesInBoth.join(', ') }}</p> }
        </div>
      }

      <!-- ================= what-if ================= -->
      @if (mode() === 'day' && whatIf(); as w) {
        <div class="panel whatif">
          <div class="head-row">
            <div><h3>What changed in {{ firstName() }}'s day</h3>
              <div class="scene-desc">The same day run with and without the change: same person, same random seeds. The detail below shows the changed day.</div></div>
            <div class="btns">
              <button (click)="keepChanges()" title="Make this part of their life (as an edited copy of the persona), so you can add more on top">Keep in their life</button>
              <button (click)="clearWhatIf()">Undo</button>
            </div>
          </div>
          <div class="ev-chips">
            @if (w.handEdited.length) {
              <span class="ev-chip"><span class="ev-ico">✋</span><span><b>Your edits</b><small>{{ w.handEdited.length }} part{{ w.handEdited.length > 1 ? 's' : '' }} changed by hand</small></span></span>
            }
            @for (e of w.events; track $index; let i = $index) {
              <span class="ev-chip"><span class="ev-ico">{{ icon(e.kind) }}</span><span><b>{{ e.label }}</b><small>{{ evWhen(e) }}{{ e.person ? ' · ' + personName(e.person) : '' }}{{ e.durationMin ? ' · ' + e.durationMin + ' min' : '' }}</small></span>
                <button class="x" (click)="removeEvent(i)" [disabled]="whatIfLoading()" title="Remove this and re-run">×</button></span>
            }
          </div>
          @for (n of w.notes; track n) { <div class="note">{{ n }}</div> }
          <h4>Mood across the day: before and after</h4>
          <div class="arc">
            @for (s of w.modified.segments; track s.label; let i = $index) {
              <div class="arc-col" [style.flex]="1" [class.faded]="w.diffs[i].beforeChange">
                <div class="mood">
                  @if (w.diffs[i].beforePositive != null) { <div class="pos ghost" [style.height.%]="w.diffs[i].beforePositive! * 100" [title]="'before: ' + (w.diffs[i].beforePositive! * 100 | number: '1.0-0') + '% positive'"></div> } @else { <div class="gap"></div> }
                  <div class="pos" [style.height.%]="(w.diffs[i].afterPositive ?? s.positiveShare) * 100" [title]="'after: ' + ((w.diffs[i].afterPositive ?? s.positiveShare) * 100 | number: '1.0-0') + '% positive'"></div>
                  @if (w.diffs[i].beforeNegative != null) { <div class="neg ghost" [style.height.%]="w.diffs[i].beforeNegative! * 100" [title]="'before: ' + (w.diffs[i].beforeNegative! * 100 | number: '1.0-0') + '% negative'"></div> } @else { <div class="gap"></div> }
                  <div class="neg" [style.height.%]="(w.diffs[i].afterNegative ?? s.negativeShare) * 100" [title]="'after: ' + ((w.diffs[i].afterNegative ?? s.negativeShare) * 100 | number: '1.0-0') + '% negative'"></div>
                </div>
                <div class="arc-label" [class.added]="w.diffs[i].added" [class.cancelled]="w.diffs[i].cancelled" [class.changed]="w.diffs[i].changed">{{ s.label }}</div>
              </div>
            }
          </div>
          <div class="legend"><span>Averaged over 3 runs.</span><span><i style="background:#2a9d8f;opacity:.35"></i><i style="background:#2a9d8f"></i>positive: before, after</span>
            <span><i style="background:#d1495b;opacity:.35"></i><i style="background:#d1495b"></i>negative: before, after</span></div>
          <table class="dtable">
            <thead><tr><th>Part of the day</th><th>Positive</th><th>Negative</th><th>Cortisol</th><th>Serotonin</th><th>Newly on their mind</th></tr></thead>
            <tbody>
              @for (d of w.diffs; track d.label; let i = $index) {
                @if (d.beforeChange) {
                  <tr class="faded"><td>{{ d.label }}</td><td colspan="5" class="muted">before the change: identical</td></tr>
                } @else if (d.added) {
                  <tr class="added-row"><td>{{ d.label }}</td><td>{{ w.modified.segments[i].positiveShare * 100 | number: '1.0-0' }}%</td><td>{{ w.modified.segments[i].negativeShare * 100 | number: '1.0-0' }}%</td>
                    <td>{{ w.modified.segments[i].chemistry['cortisol'] | number: '1.2-2' }}</td><td>{{ w.modified.segments[i].chemistry['serotonin'] | number: '1.2-2' }}</td>
                    <td class="themes-cell">{{ themeNames(w.modified.segments[i]) }}</td></tr>
                } @else {
                  <tr [class.noisy]="isNoise(d)" [class.cancelled-row]="d.cancelled" [class.changed-row]="d.changed" [title]="isNoise(d) ? 'Within run-to-run variation (±' + ((d.noise ?? 0) * 200 | number: '1.0-0') + ' points)' : ''">
                    <td>{{ d.label }}@if (d.was && d.changed && !d.cancelled) { <span class="muted small was"> was {{ d.was }}</span> }@if (isNoise(d)) { <span class="muted small"> ≈ no clear change</span> }</td>
                    <td [class.good]="(d.positiveShare ?? 0) > 0.03" [class.bad]="(d.positiveShare ?? 0) < -0.03">{{ pts(d.positiveShare) }}</td>
                    <td [class.good]="(d.negativeShare ?? 0) < -0.03" [class.bad]="(d.negativeShare ?? 0) > 0.03">{{ pts(d.negativeShare) }}</td>
                    <td [class.good]="(d.chemistry?.['cortisol'] ?? 0) < -0.02" [class.bad]="(d.chemistry?.['cortisol'] ?? 0) > 0.02">{{ sgn(d.chemistry?.['cortisol']) }}</td>
                    <td [class.good]="(d.chemistry?.['serotonin'] ?? 0) > 0.02" [class.bad]="(d.chemistry?.['serotonin'] ?? 0) < -0.02">{{ sgn(d.chemistry?.['serotonin']) }}</td>
                    <td class="themes-cell">{{ (d.newThemes ?? []).slice(0, 3).join(', ') }}</td></tr>
                }
              }
            </tbody>
          </table>
          <div class="muted small">Positive and negative are changes in percentage points of thinking time, averaged over 3 runs of each day; cortisol and serotonin are changes in the part's mean level (1 = typical).
            Effect sizes are illustrative; they follow the direction of published findings (exercise lowers stress hormones for hours, bad news keeps resurfacing, meals and calls lift mood).</div>
        </div>
      }

      <!-- ================= day ================= -->
      @if (mode() === 'day' && dayResult(); as d) {
        <div class="panel">
          <div class="head-row">
            <div><h3>3 · {{ firstName() }}'s day: {{ d.dayName }}</h3>
              <div class="scene-desc">One continuous mind across {{ d.segments.length }} parts of the day ({{ d.durationSec }} s of sampled thought)@if (d.learnedLinksUsed) { · {{ d.learnedLinksUsed }} learned associations }</div></div>
            <button (click)="askAiDay()">Ask the AI about this day →</button>
          </div>
          <div class="arc">
            @for (s of d.segments; track s.label) {
              <div class="arc-col" [style.flex]="s.end - s.start">
                <div class="mood"><div class="pos" [style.height.%]="s.positiveShare * 100"></div><div class="neg" [style.height.%]="s.negativeShare * 100"></div></div>
                <div class="arc-label">{{ s.label }}</div>
              </div>
            }
          </div>
          <div class="legend"><span><i style="background:#2a9d8f"></i>share of time on positive thoughts</span><span><i style="background:#d1495b"></i>on negative thoughts</span></div>
          <h4>Stream of thought across the day</h4>
          <thought-timeline [thoughts]="d.thoughts" [events]="d.scenario.events" [duration]="d.durationSec" />
          <h4>Brain chemistry across the day</h4>
          <line-chart [series]="chem(d.neuromodulators)" [x]="d.time" [height]="200" [spans]="daySpans(d)" />
        </div>
        <div class="parts-grid">
          @for (s of d.segments; track s.label; let i = $index) {
            <div class="panel part-card">
              <div class="part-top"><b>{{ s.label }}</b><span class="muted small">{{ sceneTail(s.sceneDescription) }}</span></div>
              <div class="part-moods">
                <span class="pill good">{{ s.positiveShare * 100 | number: '1.0-0' }}% positive</span>
                <span class="pill bad">{{ s.negativeShare * 100 | number: '1.0-0' }}% negative</span>
                <span class="pill">{{ s.memoryShare * 100 | number: '1.0-0' }}% in memories</span>
              </div>
              <div class="chem-row">
                @for (k of chemKeys; track k) { <span [title]="'mean ' + k">{{ k.slice(0, 4) }} <b>{{ s.chemistry[k] | number: '1.2-2' }}</b></span> }
              </div>
              <div class="chips">@for (t of s.themes.slice(0, 4); track t.name) { <span class="link-chip" [style.borderColor]="cat(t.category).color"><i [style.background]="cat(t.category).color"></i>{{ t.name }}</span> }</div>
              @for (m of s.memories.slice(0, 3); track m.title) {
                <div class="why small"><span class="vbar" [style.background]="vc(m.valence)"></span><b>{{ m.title }}</b>
                  @if (m.triggers.length) { <span class="muted">← {{ m.triggers.slice(0, 3).join(', ') }}</span> } @else { <span class="muted">← association</span> }</div>
              }
              <button class="link narrate-part" (click)="narrateSegment(d, i)" [disabled]="narrating()">✎ Narrate this part</button>
              @if (segmentNarration()[i]; as n) { <div class="monologue small"><p>{{ n.answer }}</p><div class="mono-cap">{{ n.mode === 'template' ? 'Template narration' : 'Written by ' + n.model }} · illustrative</div></div> }
            </div>
          }
        </div>
      }

      @if (!result() && !comparison() && !dayResult() && !loading()) {
        <div class="panel empty">
          <h2>See a person's thoughts form, then change their world</h2>
          <p>Pick a person, choose a preset or build a scene (where they are, who's with them, the season, the weather, what they're eating, how they slept) and run it.
            You'll see their stream of thought, which memories came back and why, and how the surroundings shifted their brain chemistry.
            <b>Compare two scenes</b> to see what one change does; <b>A day in the life</b> runs several scenes through one continuous mind, so a stressful shift lingers into the evening.</p>
        </div>
      }
    </section>
  </div>`,
  styles: [`
    .lab { display: grid; grid-template-columns: 300px minmax(0, 1fr); gap: 16px; align-items: start; }
    @media (max-width: 1050px) { .lab { grid-template-columns: 1fr; } }
    .who { position: sticky; top: 12px; max-height: calc(100vh - 90px); overflow: auto; }
    .pick { display: flex; flex-direction: column; gap: 6px; }
    .person-card { display: flex; gap: 10px; align-items: center; text-align: left; padding: 8px; border-radius: 10px; }
    .person-card.on { border-color: var(--accent); background: rgba(61,111,182,.08); }
    .person-card small { display: block; color: var(--muted); font-size: 11.5px; }
    .avatar { width: 34px; height: 34px; border-radius: 50%; background: var(--accent); color: #fff; display: grid; place-items: center; font-weight: 700; font-size: 13px; flex: none; }
    .avatar.face { padding: 0; object-fit: cover; background: var(--surface-2); box-shadow: 0 0 0 2px var(--surface), 0 0 0 3px var(--border); }
    .person-card.on .avatar.face { box-shadow: 0 0 0 2px var(--surface), 0 0 0 3px var(--accent); }
    .face-wrap { position: relative; flex: none; display: inline-flex; }
    .saved-badge { position: absolute; right: -3px; bottom: -3px; width: 15px; height: 15px; border-radius: 50%; background: #59a14f; color: #fff;
      font-size: 9px; font-style: normal; display: grid; place-items: center; box-shadow: 0 0 0 2px var(--surface); }
    .profile { display: flex; gap: 12px; align-items: center; margin: 14px 0 4px; }
    .profile b { display: block; font-size: 15px; } .profile small { display: block; color: var(--muted); font-size: 12px; }
    .profile .saved-tag { color: #59a14f; }
    .portrait { width: 76px; height: 76px; border-radius: 50%; flex: none; object-fit: cover; box-shadow: 0 0 0 3px var(--surface), 0 0 0 4px var(--accent); }
    .portrait.initials { background: var(--accent); color: #fff; display: grid; place-items: center; font-size: 24px; font-weight: 700; }
    .avatar.custom { background: #b07aa1; } .avatar.saved { background: #59a14f; }
    .saved-lbl { margin: 6px 0 0; } .saved-row, .hist-row { display: flex; gap: 2px; align-items: center; } .saved-row .person-card { flex: 1; min-width: 0; }
    .x { border: none; background: none; color: var(--muted); font-size: 16px; padding: 0 6px; }
    .history .hist { flex: 1; min-width: 0; text-align: left; display: flex; flex-direction: column; gap: 1px; padding: 6px 8px; margin: 3px 0; font-size: 12px; }
    .hist-row.on .hist { border-color: var(--accent); }
    .hist-top { display: flex; justify-content: space-between; align-items: center; } .hist-top small { color: var(--muted); }
    .hist-title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-weight: 600; }
    .kind { font-size: 10px; text-transform: uppercase; letter-spacing: .04em; border-radius: 6px; padding: 0 6px; background: var(--surface-2); color: var(--muted); }
    .kind[data-k="what-if"] { color: var(--accent); } .kind[data-k="day"] { color: #59a14f; } .kind[data-k="compare"] { color: #f28e2b; }
    .custom-row { display: flex; justify-content: space-between; align-items: center; margin: 8px 0; font-size: 12px; }
    .file { color: var(--accent); cursor: pointer; } .file input { display: none; }
    .bio { font-size: 13px; color: var(--muted); }
    .traits { margin: 8px 0; } .trait { display: grid; grid-template-columns: 112px 1fr 32px; gap: 6px; align-items: center; font-size: 12px; margin: 3px 0; }
    .trait .bar { height: 6px; background: var(--grid); border-radius: 3px; } .trait .bar div { height: 100%; background: var(--accent); border-radius: 3px; }
    .trait b { text-align: right; font-variant-numeric: tabular-nums; font-weight: 500; }
    details { font-size: 12.5px; margin: 6px 0; } summary { cursor: pointer; font-weight: 600; }
    .mini { list-style: none; padding: 0; margin: 4px 0; } .mini li { padding: 2px 0; } .mini small { color: var(--muted); }
    .dot { display: inline-block; width: 8px; height: 8px; border-radius: 50%; margin-right: 6px; }
    .note { font-size: 11.5px; color: var(--muted); border-left: 3px solid var(--border); padding-left: 8px; }
    .small { font-size: 11.5px; }
    .main { display: flex; flex-direction: column; gap: 16px; min-width: 0; }
    .head-row { display: flex; justify-content: space-between; align-items: center; gap: 10px; flex-wrap: wrap; }
    .btns { display: flex; gap: 8px; }
    .modes button { font-size: 12.5px; padding: 5px 12px; }
    .targets, .day-head { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; margin: 8px 0; }
    .ab { display: flex; } .ab button { border-radius: 0; } .ab button:first-child { border-radius: 8px 0 0 8px; } .ab button:last-child { border-radius: 0 8px 8px 0; }
    .ab button.on, .seg button.on, .chip.on, .part.on { background: var(--accent); border-color: var(--accent); color: #fff; }
    .part.on small { color: rgba(255,255,255,.8); }
    .presets { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; margin: 8px 0 4px; } .lbl { font-size: 12px; color: var(--muted); margin-right: 4px; }
    .parts { display: grid; grid-template-columns: repeat(auto-fill, minmax(170px, 1fr)); gap: 6px; margin: 6px 0; }
    .part { text-align: left; display: flex; flex-direction: column; gap: 2px; padding: 6px 10px; font-size: 12.5px; }
    .part small { color: var(--muted); font-size: 11px; text-transform: capitalize; }
    .editing-label { font-size: 12px; color: var(--accent); font-weight: 600; margin: 8px 0 6px; }
    .chip { font-size: 12px; border-radius: 14px; padding: 3px 10px; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 10px 18px; }
    .f { display: flex; flex-direction: column; gap: 4px; font-size: 12px; color: var(--muted); } .f b { color: var(--text); font-weight: 600; }
    .f.wide { grid-column: 1 / -1; } .f select { width: 100%; } .checkf { flex-direction: row; align-items: center; gap: 6px; color: var(--text); }
    .chips { display: flex; flex-wrap: wrap; gap: 6px; }
    .seg { display: flex; flex-wrap: wrap; gap: 4px; } .seg button { font-size: 12px; padding: 4px 9px; text-transform: capitalize; }
    .events-note { font-size: 12px; color: var(--muted); margin-top: 8px; }
    .run-row { display: flex; align-items: flex-end; gap: 14px; margin-top: 14px; flex-wrap: wrap; } .dur { width: 110px; }
    .scene-desc { font-size: 12.5px; color: var(--muted); }
    h4 { font-size: 12px; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); margin: 14px 0 6px; }
    .metrics { display: grid; grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); gap: 8px; margin-top: 10px; }
    .metric { background: var(--surface-2); border-radius: 8px; padding: 8px 10px; } .m-label { font-size: 11px; color: var(--muted); } .m-val { font-size: 19px; font-weight: 600; font-variant-numeric: tabular-nums; }
    .monologue { margin: 12px 0 4px; padding: 12px 16px; border-left: 3px solid #b07aa1; background: var(--surface-2); border-radius: 0 10px 10px 0; }
    .monologue p { margin: 0; font-style: italic; line-height: 1.6; white-space: pre-wrap; }
    .monologue.small p { font-size: 12.5px; }
    .mono-cap { font-size: 11px; color: var(--muted); margin-top: 6px; }
    .chain { display: flex; flex-wrap: wrap; gap: 4px 2px; align-items: center; margin-top: 10px; max-height: 200px; overflow: auto; padding: 4px; }
    .chain.small { max-height: 140px; }
    .link-chip { font-size: 12px; border: 1px solid; border-radius: 12px; padding: 1px 8px 1px 6px; display: inline-flex; align-items: center; gap: 5px; background: var(--surface); }
    .link-chip i, .legend i, .tname i { width: 7px; height: 7px; border-radius: 50%; display: inline-block; flex: none; }
    .arrow { color: var(--muted); font-size: 11px; }
    .legend { display: flex; flex-wrap: wrap; gap: 10px; font-size: 11px; color: var(--muted); margin-top: 6px; } .legend span { display: inline-flex; gap: 4px; align-items: center; }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; } @media (max-width: 1300px) { .two { grid-template-columns: 1fr; } }
    .mem { padding: 8px 0; border-bottom: 1px solid var(--grid); } .mem-top { display: flex; gap: 8px; align-items: center; font-size: 13px; } .mem-top .muted { margin-left: auto; font-size: 12px; white-space: nowrap; }
    .vbar { width: 4px; height: 16px; border-radius: 2px; flex: none; display: inline-block; }
    .why { margin: 4px 0 0 12px; font-size: 12px; display: flex; flex-wrap: wrap; gap: 4px; align-items: center; }
    .trig { font-size: 11.5px; background: var(--surface-2); border-radius: 10px; padding: 1px 8px; display: inline-block; margin: 2px 2px 0 0; }
    .theme { display: grid; grid-template-columns: minmax(0, 1.4fr) 1fr 40px; gap: 8px; align-items: center; font-size: 12.5px; margin: 4px 0; }
    .tname { display: inline-flex; gap: 6px; align-items: center; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .tbar { height: 8px; background: var(--grid); border-radius: 4px; } .tbar div { height: 100%; border-radius: 4px; }
    .theme b { text-align: right; font-variant-numeric: tabular-nums; }
    .factor { font-size: 12.5px; padding: 6px 0; border-bottom: 1px solid var(--grid); } .factor > b { display: block; } .factor > span { color: var(--muted); display: block; margin: 1px 0 3px; }
    .delta { font-size: 11px; border-radius: 8px; padding: 0 6px; margin-right: 4px; background: var(--surface-2); }
    .delta.up { color: #2a9d8f; } .delta.down { color: var(--neg); }
    td.good { color: #2a9d8f; font-weight: 600; } td.bad { color: var(--neg); font-weight: 600; }
    .diff-summary { font-size: 14px; background: var(--surface-2); border-radius: 8px; padding: 10px 12px; }
    .cmp { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; } @media (max-width: 1100px) { .cmp { grid-template-columns: 1fr; } }
    .side { border: 1px solid var(--border); border-radius: 10px; padding: 10px 12px; min-width: 0; }
    .side-head { display: flex; gap: 8px; align-items: center; } .badge { background: var(--accent); color: #fff; border-radius: 6px; padding: 0 7px; font-weight: 700; font-size: 12px; }
    .dtable { width: 100%; border-collapse: collapse; font-size: 13px; margin-top: 14px; }
    .dtable th, .dtable td { padding: 5px 8px; border-bottom: 1px solid var(--grid); text-align: right; font-variant-numeric: tabular-nums; }
    .dtable th:first-child, .dtable td:first-child { text-align: left; } .dtable th { color: var(--muted); font-weight: 600; font-size: 12px; }
    .arc { display: flex; gap: 6px; align-items: flex-start; margin-top: 12px; }
    .arc-col { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
    .mood { height: 90px; display: flex; align-items: flex-end; gap: 3px; background: var(--surface-2); border-radius: 6px; padding: 4px; }
    .mood div { flex: 1; border-radius: 3px 3px 0 0; } .mood .pos { background: #2a9d8f; } .mood .neg { background: #d1495b; }
    .arc-label { font-size: 11px; color: var(--muted); line-height: 1.25; }
    .parts-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 12px; }
    .part-card { display: flex; flex-direction: column; gap: 6px; font-size: 12.5px; }
    .part-top { display: flex; flex-direction: column; }
    .part-moods { display: flex; gap: 6px; flex-wrap: wrap; }
    .pill { font-size: 11px; border-radius: 10px; padding: 1px 8px; background: var(--surface-2); }
    .pill.good { color: #2a9d8f; } .pill.bad { color: var(--neg); }
    .chem-row { display: flex; gap: 10px; font-size: 11px; color: var(--muted); flex-wrap: wrap; } .chem-row b { color: var(--text); font-variant-numeric: tabular-nums; }
    .narrate-part { align-self: flex-start; font-size: 12px; text-transform: none; letter-spacing: 0; }
    .addbox { margin: 12px 0 4px; padding: 12px; border: 1px dashed var(--accent); border-radius: 10px; display: flex; flex-direction: column; gap: 8px; background: rgba(61,111,182,.04); }
    .add-title { font-weight: 600; font-size: 13px; }
    .add-input { font: inherit; font-size: 14px; padding: 8px 10px; border: 1px solid var(--border); border-radius: 8px; background: var(--surface); color: var(--text); width: 100%; box-sizing: border-box; }
    .add-input:focus { outline: none; border-color: var(--accent); }
    .add-examples { align-items: center; } .add-row { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
    .time-in { font: inherit; padding: 4px 8px; border: 1px solid var(--border); border-radius: 8px; background: var(--surface); color: var(--text); }
    .whatif { border-left: 4px solid var(--accent); }
    .part-wrap { position: relative; display: flex; } .part-wrap .part { flex: 1; padding-right: 22px; }
    .part-x { position: absolute; top: 2px; right: 2px; border: none; background: none; color: var(--muted); font-size: 14px; padding: 0 5px; line-height: 1.4; }
    .part-x:hover:not(:disabled) { color: var(--neg); }
    .part.edited { border-style: dashed; } .edit-dot { color: #f28e2b; font-size: 9px; vertical-align: middle; margin-left: 3px; }
    .edited-bar { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; margin: 8px 0 0; padding: 8px 12px; border-radius: 8px; background: rgba(242,142,43,.1); font-size: 12.5px; }
    .arc-label.cancelled { text-decoration: line-through; color: var(--neg); } .arc-label.changed { color: #f28e2b; font-weight: 600; }
    tr.cancelled-row td:first-child { color: var(--neg); } tr.changed-row td:first-child { color: #f28e2b; } .was { text-decoration: line-through; }
    .ev-chips { display: flex; flex-wrap: wrap; gap: 8px; margin: 10px 0 6px; }
    .ev-chip { display: inline-flex; align-items: center; gap: 8px; border: 1px solid var(--border); border-radius: 10px; padding: 5px 6px 5px 10px; background: var(--surface-2); font-size: 12.5px; }
    .ev-chip small { display: block; color: var(--muted); font-size: 11px; } .ev-ico { font-size: 16px; }
    .ev-chip .x { border: none; background: none; font-size: 16px; padding: 0 4px; color: var(--muted); }
    .mood .ghost { opacity: .35; } .mood .gap { flex: 1; }
    .arc-col.faded { opacity: .5; } .arc-label.added { color: var(--accent); font-weight: 600; }
    tr.faded td { opacity: .6; } tr.added-row td { background: rgba(61,111,182,.07); } tr.added-row td:first-child { color: var(--accent); font-weight: 600; }
    tr.noisy td { color: var(--muted); } tr.noisy td.good, tr.noisy td.bad { color: var(--muted); font-weight: 400; }
    .themes-cell { text-align: left !important; font-size: 12px; color: var(--muted); }
    .empty { color: var(--muted); } .empty h2 { color: var(--text); }
    .error { color: var(--neg); font-size: 12px; }
  `],
})
export class PersonaLabPage {
  private api = inject(Api);
  private state = inject(AppState);
  readonly seasons = SEASONS; readonly weather = WEATHER; readonly activities = ACTIVITIES;
  readonly chemKeys = ['serotonin', 'dopamine', 'norepinephrine', 'cortisol', 'adenosine'];
  readonly legend = ['person', 'place', 'memory', 'food', 'worry', 'hope', 'body', 'environment', 'work'].map(k => CATEGORY[k]);

  readonly personas = signal<PersonaSummary[]>([]);
  readonly selectedId = signal<string>('');
  readonly persona = signal<Persona | null>(null);
  readonly custom = signal<Persona | null>(null);
  readonly customErrors = signal<string[]>([]);

  readonly mode = signal<Mode>('single');
  readonly target = signal<Target>('A');
  readonly sceneA = signal<Scene>(blankScene());
  readonly sceneB = signal<Scene>(blankScene());
  readonly labelA = signal('Scene A');
  readonly labelB = signal('Scene B');
  readonly dayIndex = signal(0);
  readonly day = signal<DayPlan | null>(null);
  readonly duration = signal(60);
  readonly useLearned = signal(true);

  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly result = signal<PersonaRun | null>(null);
  readonly comparison = signal<PersonaCompare | null>(null);
  readonly dayResult = signal<DayRun | null>(null);
  readonly narration = signal<Answer | null>(null);
  readonly segmentNarration = signal<Record<number, Answer>>({});
  readonly narrating = signal(false);
  readonly history = signal<HistoryRun[]>([]);
  readonly openRunId = signal<number | null>(null);
  readonly storedNarrations = signal<HistoryDetail['narrations']>([]);
  readonly builtins = computed(() => this.personas().filter(p => !p.saved));
  readonly savedPersonas = computed(() => this.personas().filter(p => p.saved));
  readonly addText = signal('');
  readonly placeMode = signal<'auto' | 'time' | 'after'>('auto');
  readonly placeTime = signal('18:00');
  readonly placeAfter = signal('');
  readonly whatIf = signal<WhatIf | null>(null);
  readonly whatIfLoading = signal(false);
  readonly examples = computed(() => {
    const p = this.persona(); if (!p) return [];
    const close = [...p.people].filter(x => !/died|late /i.test(x.relation) && x.relation !== 'cat' && x.relation !== 'dog')
      .sort((a, b) => (b.closeness ?? 0) - (a.closeness ?? 0))[0];
    const adds = ['1 hr cardio in the evening', '30 min walk with a friend in the evening', 'a nutritious meal for dinner',
      close ? `phone call from ${close.name.split(' (')[0]}` : 'phone call from a loved one', 'a call from an old friend',
      'sad news at 3pm', 'missed breakfast', 'no morning coffee', '20 min nap at 3pm'];
    const segs = this.day()?.segments ?? [];
    const name = (l: string) => l.replace(/^[＋+✕✎\s]*\d{1,2}:\d{2}\s*·\s*/, '');
    const fun = segs.find(x => ['social', 'exercise'].includes(x.scene.activity ?? ''));
    const work = segs.find(x => x.scene.activity === 'work');
    const withPeople = segs.find(x => (x.scene.people ?? []).some(id => p.people.find(q => q.id === id && !/died|late |cat|dog/i.test(q.relation))));
    const edits: string[] = [];
    if (fun) edits.push(`${name(fun.label)} is cancelled`);
    if (work) edits.push(`${name(work.label).replace(/^The /, 'the ')} goes badly`);
    if (withPeople) {
      const who = p.people.find(q => withPeople.scene.people!.includes(q.id) && !/died|late |cat|dog/i.test(q.relation))!;
      edits.push(`${who.name.split(' (')[0]} can't make ${name(withPeople.label).toLowerCase().replace(/ with .*/, '')}`);
    }
    const outdoor = segs.find(x => ['exercise', 'commute'].includes(x.scene.activity ?? '') && x.scene.weather !== 'sunny');
    if (outdoor) edits.push(`${name(outdoor.label)} in the sunshine`);
    return [...adds.slice(0, 6), ...edits, ...adds.slice(6)];
  });
  readonly learned = signal<LearnedLink[] | null>(null);
  readonly learnedStatus = signal<string>('');

  readonly scene = computed<Scene>(() => {
    const t = this.target();
    if (typeof t === 'number') return { ...blankScene(), ...(this.day()?.segments[t]?.scene ?? {}) };
    return t === 'B' && this.mode() === 'compare' ? this.sceneB() : this.sceneA();
  });
  readonly editingLabel = computed(() => {
    const t = this.target();
    if (typeof t === 'number') return `Editing: ${this.day()?.segments[t]?.label ?? ''}`;
    if (this.mode() === 'compare') return `Editing scene ${t}: ${t === 'B' ? this.labelB() : this.labelA()}`;
    return `Scene: ${this.labelA()}`;
  });
  readonly runLabel = computed(() => this.mode() === 'compare' ? '▶ Run both scenes' : this.mode() === 'day' ? '▶ Run the day' : '▶ Run');
  readonly firstName = computed(() => (this.persona()?.name ?? '').split(' ')[0]);
  readonly traitRows = computed(() => {
    const t = this.persona()?.personality ?? {};
    return [['openness', 'Openness'], ['conscientiousness', 'Conscientiousness'], ['extraversion', 'Extraversion'],
      ['agreeableness', 'Agreeableness'], ['neuroticism', 'Neuroticism'], ['mindfulness', 'Mindfulness']]
      .map(([k, label]) => ({ k, label, v: t[k] ?? (k === 'mindfulness' ? 0 : 0.5) }));
  });

  constructor() {
    // deep links: ?persona=maya&preset=0&run · &compare=1 · &day=0
    const q = new URLSearchParams(location.search);
    this.api.personas().subscribe(ps => {
      this.personas.set(ps);
      if (!ps.length) return;
      const wanted = ps.find(p => p.id === q.get('persona'))?.id ?? ps.find(p => p.id === 'maya')?.id ?? ps[0].id;
      this.choose(wanted, () => {
        const p = this.persona()!;
        if (q.has('day')) { this.setMode('day'); this.pickDay(+(q.get('day') || 0)); }
        else {
          const a = p.scenes?.[+(q.get('preset') ?? -1)];
          if (a) this.applyPreset(a.scene, a.name);
          const b = q.has('compare') ? p.scenes?.[+(q.get('compare') ?? -1)] : undefined;
          if (b) { this.setMode('compare'); this.target.set('B'); this.applyPreset(b.scene, b.name); this.target.set('A'); }
        }
        if (q.has('run')) this.run();
      });
    });
  }

  // ---------- persona selection ----------
  choose(id: string, then?: () => void) {
    this.selectedId.set(id);
    this.clearResults(); this.learned.set(null); this.learnedStatus.set('');
    this.api.persona(id).subscribe(p => { this.setPersona(p); then?.(); });
    this.loadHistory();
  }
  selectCustom() {
    const c = this.custom(); if (!c) return;
    this.selectedId.set('custom'); this.clearResults(); this.useLearned.set(false); this.setPersona(c);
  }
  private setPersona(p: Persona) {
    this.persona.set(p);
    const first = p.scenes?.[0], second = p.scenes?.[1];
    this.sceneA.set({ ...blankScene(), ...(first?.scene ?? {}) }); this.labelA.set(first?.name ?? 'Scene A');
    this.sceneB.set({ ...blankScene(), ...(second?.scene ?? first?.scene ?? {}) }); this.labelB.set(second?.name ?? 'Scene B');
    this.pickDay(0);
    if (this.mode() === 'day' && !p.days?.length) this.setMode('single');
  }
  private clearResults() { this.openRunId.set(null); this.storedNarrations.set([]); this.whatIf.set(null); this.result.set(null); this.comparison.set(null); this.dayResult.set(null); this.narration.set(null); this.segmentNarration.set({}); }

  setMode(m: Mode) { this.mode.set(m); this.target.set(m === 'day' ? 0 : 'A'); this.error.set(null); }
  pickDay(i: number) {
    const d = this.persona()?.days?.[i];
    this.dayIndex.set(i); this.whatIf.set(null);
    this.day.set(d ? JSON.parse(JSON.stringify(d)) : null);    // an editable copy
    if (this.mode() === 'day') this.target.set(0);
  }

  // ---------- editing ----------
  patch(p: Partial<Scene>) {
    const t = this.target();
    if (typeof t === 'number') {
      const d = this.day(); if (!d) return;
      const segments = d.segments.map((s, i) => i === t ? { ...s, scene: { ...blankScene(), ...s.scene, ...p } } : s);
      this.day.set({ ...d, segments });
      return;
    }
    const sig = t === 'B' && this.mode() === 'compare' ? this.sceneB : this.sceneA;
    sig.set({ ...sig(), ...p });
    (t === 'B' && this.mode() === 'compare' ? this.labelB : this.labelA).set('Custom scene');
  }
  togglePerson(id: string) {
    const ps = this.scene().people;
    this.patch({ people: ps.includes(id) ? ps.filter(x => x !== id) : [...ps, id] });
  }
  applyPreset(s: Scene, name: string) {
    const v = { ...blankScene(), ...s };
    if (this.target() === 'B' && this.mode() === 'compare') { this.sceneB.set(v); this.labelB.set(name); } else { this.sceneA.set(v); this.labelA.set(name); }
  }
  copyAtoB() { this.sceneB.set({ ...this.sceneA(), people: [...this.sceneA().people] }); this.labelB.set(this.labelA() + ' (edited)'); this.target.set('B'); }

  // ---------- running ----------
  private who() { return this.selectedId() === 'custom' ? { persona: this.custom()! } : { personaId: this.selectedId() }; }
  private learnedOn() { return this.useLearned() && this.selectedId() !== 'custom'; }

  run() {
    if (!this.persona()) return;
    this.loading.set(true); this.error.set(null); this.narration.set(null); this.segmentNarration.set({});
    const fail = (e: any) => { this.replayId = null; this.error.set(e?.error?.message ?? e?.message ?? 'Run failed — is the backend running?'); this.loading.set(false); };
    const name = this.persona()!.name;
    if (this.mode() === 'compare') {
      this.api.comparePersona(this.who(), this.sceneA(), this.sceneB(), this.labelA(), this.labelB(), this.duration(), 7, this.learnedOn(), this.replayId == null).subscribe({
        next: c => { this.ranAs(c); this.comparison.set(c); this.loading.set(false); this.publishCompare(c, `${name}: ${c.labelA} vs ${c.labelB}`); },
        error: fail,
      });
    } else if (this.mode() === 'day') {
      this.api.dayPersona(this.who(), this.day()!, 7, this.learnedOn(), this.replayId == null).subscribe({
        next: d => { this.ranAs(d); this.dayResult.set(d); this.loading.set(false); this.publishDay(d, `${name}: ${d.dayName}`); },
        error: fail,
      });
    } else {
      this.api.simulatePersona(this.who(), this.sceneA(), this.duration(), 7, this.learnedOn(), this.replayId == null).subscribe({
        next: r => { this.ranAs(r); this.result.set(r); this.loading.set(false); this.publishRun(r, `${name}: ${this.labelA()}`); },
        error: fail,
      });
    }
  }

  // ---------- remove / change / hand edits ----------
  /** Parts of the editable day that differ from the persona's original day. */
  readonly editedParts = computed(() => {
    const d = this.day(), orig = this.persona()?.days?.[this.dayIndex()];
    if (!d || !orig) return [];
    const norm = (sc: Scene) => JSON.stringify({ ...blankScene(), ...sc, people: [...(sc.people ?? [])].sort() });
    return d.segments.filter(s => { const o = orig.segments.find(x => x.label === s.label); return !o || norm(o.scene) !== norm(s.scene); }).map(s => s.label);
  });
  private originalDay() { return this.persona()?.days?.[this.dayIndex()] ?? null; }
  cancelPart(label: string) {
    const name = label.replace(/^[＋+✕✎\s]*\d{1,2}:\d{2}\s*·\s*/, '');
    const ev: LifeEvent = { text: `${name} is cancelled`, kind: 'cancel', hour: null, after: null, durationMin: null, intensity: null, valence: null,
      person: null, food: null, scope: 'day', label: `Cancel: ${name}`, target: label, change: null };
    const existing = (this.whatIf()?.events ?? []).filter(e => !(e.kind === 'cancel' && e.target === label));
    this.runWhatIf({ events: [...existing, ev] });
  }
  compareEdits() { this.runWhatIf({ events: this.whatIf()?.events ?? [] }); }
  resetDay() { this.pickDay(this.dayIndex()); this.dayResult.set(null); }

  // ---------- add something to their day ----------
  addExample(x: string) { const t = this.addText().trim(); this.addText.set(t ? `${t}; ${x}` : x); }
  addToDay() {
    const text = this.addText().trim(); const d = this.day();
    if (!text || !d || this.whatIfLoading()) return;
    const pm = this.placeMode();
    const [hh, mm] = this.placeTime().split(':').map(Number);
    const hour = pm === 'time' && !isNaN(hh) ? hh + (mm || 0) / 60 : null;
    const after = pm === 'after' ? (this.placeAfter() || d.segments[0]?.label) : null;
    this.runWhatIf({ text, hour, after });
  }
  removeEvent(i: number) {
    const w = this.whatIf(); if (!w) return;
    const events = w.events.filter((_, j) => j !== i);
    if (!events.length && !w.handEdited.length) { this.clearWhatIf(); return; }
    this.runWhatIf({ events });
  }
  clearWhatIf() {
    const w = this.whatIf(); this.whatIf.set(null);
    if (w) { this.dayResult.set(w.baseline); this.segmentNarration.set({}); }
  }
  keepChanges() {
    const w = this.whatIf(), p = this.persona(); if (!w || !p) return;
    const idx = this.dayIndex(), original = p.days?.[idx];
    const days = [...(p.days ?? [])]; days[idx] = { ...w.modifiedDay, name: original?.name ?? w.modifiedDay.name };
    const kept: Persona = { ...w.modifiedPersona, days };
    const baseId = this.selectedId() === 'custom' ? null : this.selectedId();
    const note = 'with ' + w.events.map(e => e.label.charAt(0).toLowerCase() + e.label.slice(1)).join(', ');
    this.api.savePersona(kept, baseId, note.slice(0, 300)).subscribe({
      next: saved => {
        this.addText.set('');
        this.api.personas().subscribe(ps => {
          this.personas.set(ps);
          this.choose(saved.id, () => { this.mode.set('day'); this.pickDay(idx); this.target.set(0); this.run(); });
        });
      },
      error: e => this.error.set(e?.error?.message ?? 'Could not save this version.'),
    });
  }
  deleteSaved(p: PersonaSummary) {
    if (!confirm(`Delete the saved version “${p.name}: ${p.note ?? ''}”? Its run history stays.`)) return;
    this.api.deleteSaved(p.id).subscribe(() => this.api.personas().subscribe(ps => {
      this.personas.set(ps);
      if (this.selectedId() === p.id) this.choose(p.baseId && ps.some(x => x.id === p.baseId) ? p.baseId : ps[0].id);
    }));
  }

  // ---------- history (SQLite) ----------
  loadHistory() {
    const id = this.selectedId(); if (!id || id === 'custom') { this.history.set([]); return; }
    this.api.history(id).subscribe({ next: h => this.history.set(h), error: () => this.history.set([]) });
  }
  private replayId: number | null = null;
  private replayNarrations: HistoryDetail['narrations'] = [];
  /** Tag a fresh result with its history id; a replay keeps the original run's id (so new narrations attach to it). */
  private ranAs<T extends { runId?: number }>(x: T): T {
    if (this.replayId != null) {
      x.runId = this.replayId; this.openRunId.set(this.replayId); this.storedNarrations.set(this.replayNarrations); this.replayId = null;
    } else { this.openRunId.set(x.runId ?? null); this.storedNarrations.set([]); this.loadHistory(); }
    return x;
  }
  deleteRun(h: HistoryRun) {
    this.api.deleteRun(h.id).subscribe(() => { if (this.openRunId() === h.id) this.openRunId.set(null); this.loadHistory(); });
  }
  /** Rebuild the inputs from the stored request and run them again (same seeds → same result), then show saved narrations. */
  replay(h: HistoryRun) {
    this.api.historyRun(h.id).subscribe(r => {
      const q = r.request ?? {};
      this.replayId = h.id; this.replayNarrations = r.narrations;
      if (h.kind === 'scene') {
        this.setMode('single'); this.sceneA.set({ ...blankScene(), ...q.scene }); this.labelA.set(h.title);
        if (q.durationSec) this.duration.set(q.durationSec);
        this.useLearned.set(!!q.learnedLinks); this.run();
      } else if (h.kind === 'compare') {
        this.setMode('compare'); this.sceneA.set({ ...blankScene(), ...q.sceneA }); this.sceneB.set({ ...blankScene(), ...q.sceneB });
        this.labelA.set(q.labelA ?? 'Scene A'); this.labelB.set(q.labelB ?? 'Scene B');
        if (q.durationSec) this.duration.set(q.durationSec);
        this.useLearned.set(!!q.learnedLinks); this.run();
      } else if (q.day) {
        this.setMode('day'); this.day.set(q.day); this.target.set(0); this.useLearned.set(!!q.learnedLinks);
        if (h.kind === 'what-if') { this.whatIf.set(null); this.runWhatIf({ events: q.events ?? [], ...(q.baseDay ? { baseDay: q.baseDay } : {}) }); }
        else this.run();
      }
    });
  }
  kindLabel(k: string) { return ({ scene: 'scene', compare: 'compare', day: 'day', 'what-if': 'what if' } as Record<string, string>)[k] ?? k; }
  ago(iso: string) {
    const s = (Date.now() - new Date(iso).getTime()) / 1000;
    if (s < 60) return 'just now'; if (s < 3600) return Math.floor(s / 60) + ' min ago'; if (s < 86400) return Math.floor(s / 3600) + ' h ago';
    return new Date(iso).toLocaleDateString();
  }
  histLine(h: HistoryRun) {
    const pc = (x?: number) => x == null ? '–' : Math.round(x * 100) + '%';
    const m = h.summary?.metrics;
    if (h.kind === 'what-if') {
      const ch = (h.summary?.changes ?? []).filter((c: any) => !c.added);
      const net = ch.reduce((a: number, c: any) => a + (c.positive ?? 0) - (c.negative ?? 0), 0);
      const n = (h.summary?.events ?? []).length;
      return `${n ? n + ' change' + (n === 1 ? '' : 's') : 'hand edits'} · later parts ${net >= 0 ? '+' : '−'}${Math.abs(Math.round(net * 100))} pts net mood`;
    }
    if (h.kind === 'compare') { const d = h.summary?.delta ?? {}; return `B vs A: positive ${d.positiveFraction >= 0 ? '+' : ''}${Math.round((d.positiveFraction ?? 0) * 100)} pts`; }
    return m ? `${pc(m.positiveFraction)} positive · ${pc(m.ruminationIndex)} rumination` : '';
  }
  private runWhatIf(req: { text?: string; events?: LifeEvent[]; hour?: number | null; after?: string | null; baseDay?: DayPlan }) {
    this.whatIfLoading.set(true); this.error.set(null);
    if (!req.baseDay && this.editedParts().length && this.originalDay()) req = { ...req, baseDay: this.originalDay()! };
    this.api.whatIf(this.who(), this.day()!, req, 7, this.learnedOn(), this.replayId == null).subscribe({
      next: w => {
        this.ranAs(w); this.whatIf.set(w); this.dayResult.set({ ...w.modified, runId: w.runId }); this.segmentNarration.set({}); this.whatIfLoading.set(false);
        if (!w.events.length) this.error.set('Nothing could be added: ' + (w.notes[0] ?? 'try wording it like the examples.'));
        this.publishWhatIf(w);
      },
      error: e => { this.replayId = null; this.error.set(e?.error?.message ?? e?.message ?? 'What-if failed — is the backend running?'); this.whatIfLoading.set(false); },
    });
  }
  private publishWhatIf(w: WhatIf) {
    const name = this.persona()?.name ?? '';
    this.state.aiContext.set({ label: `${name}: what if ${w.events.map(e => e.label).join(' + ')}`, payload: {
      scenarioName: `${name}'s day with: ${w.events.map(e => e.label).join('; ')}`, ...this.base(),
      added: w.events.map(e => ({ what: e.label, kind: e.kind, when: this.evWhen(e) })), notes: w.notes,
      changesByPart: w.diffs.filter(d => !d.beforeChange).map((d, i) => d.added
        ? { part: d.label, newPart: true }
        : { part: d.label, positivePoints: Math.round((d.positiveShare ?? 0) * 100), negativePoints: Math.round((d.negativeShare ?? 0) * 100),
            cortisol: Math.round((d.chemistry?.['cortisol'] ?? 0) * 100) / 100, serotonin: Math.round((d.chemistry?.['serotonin'] ?? 0) * 100) / 100,
            withinNoise: this.isNoise(d), newThemes: d.newThemes }) } });
  }
  baseSeg(w: WhatIf, label: string) { return w.baseline.segments.find(s => s.label === label) ?? null; }
  isNoise(d: SegmentDiff) {
    const net = (d.positiveShare ?? 0) - (d.negativeShare ?? 0);
    const chem = Math.abs(d.chemistry?.['cortisol'] ?? 0) > 0.02 || Math.abs(d.chemistry?.['serotonin'] ?? 0) > 0.02;
    return !chem && Math.abs(net) < 2 * (d.noise ?? 0);
  }
  pts(x?: number) { const v = Math.round((x ?? 0) * 100); return (v > 0 ? '+' : v < 0 ? '−' : '±') + Math.abs(v); }
  sgn(x?: number) { const v = x ?? 0; return (v > 0.005 ? '+' : v < -0.005 ? '−' : '±') + Math.abs(v).toFixed(2); }
  themeNames(s: { themes: { name: string }[] }) { return s.themes.slice(0, 3).map(t => t.name).join(', '); }
  personName(id: string) { return this.persona()?.people.find(p => p.id === id)?.name ?? id; }
  icon(kind: string) {
    return ({ exercise: '🏃', walk: '🚶', meal: '🍲', skip_meal: '🍽', caffeine: '☕', skip_caffeine: '☕', call: '📞', visit: '🏠',
      news: '📰', nap: '😴', life: '🌱', cancel: '✕', change: '✎' } as Record<string, string>)[kind] ?? '＋';
  }
  evWhen(e: LifeEvent) {
    if (e.kind === 'cancel') return 'removed from the day';
    if (e.kind === 'change') return 'changes ' + (e.target ?? '').replace(/^[＋+✕✎\s]*\d{1,2}:\d{2}\s*·\s*/, '');
    if (e.scope === 'life' || e.kind === 'life') return 'in their life';
    if (e.after) return 'after ' + e.after.replace(/^\d{2}:\d{2} · /, '');
    if (e.hour != null) { const h = Math.floor(e.hour), m = Math.round((e.hour - h) * 60); return `at ${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`; }
    return 'at the usual time';
  }

  // ---------- inner monologue ----------
  private thoughtsFor(list: ThoughtEvent[], from = 0, to = Infinity) {
    return list.filter(t => t.end > from && t.start < to)
      .map(t => ({ concept: t.concept, category: t.category, seconds: Math.min(t.end, to) - Math.max(t.start, from), source: t.source }));
  }
  /** Ground truth for the narrator: who each person is, and where/when each surfaced memory happened. */
  private facts(memoryTitles: string[]) {
    const p = this.persona()!;
    const placeName = (id: string | null) => p.places.find(x => x.id === id)?.name;
    const people = p.people.map(x => `${x.name}: ${x.relation}${x.note ? ' (' + x.note + ')' : ''}`);
    const mems = p.memories.filter(m => memoryTitles.includes(m.title)).map(m =>
      `${m.title}: at age ${m.age}, ${[m.season, m.weather, m.timeOfDay].filter(Boolean).join(', ')}${placeName(m.place) ? ', at ' + placeName(m.place) : ''}`);
    return [...people, ...mems];
  }
  narrateRun(r: PersonaRun) {
    this.narrating.set(true);
    this.api.narrate({ personaName: this.persona()!.name, bio: this.persona()!.bio, scene: r.sceneDescription,
      thoughts: this.thoughtsFor(r.thoughts), memories: r.memoriesSurfaced.map(m => ({ title: m.title, triggers: m.triggers })),
      facts: this.facts(r.memoriesSurfaced.map(m => m.title)) }, r.runId, 'whole')
      .subscribe({ next: a => { this.narration.set(a); this.narrating.set(false); this.loadHistory(); }, error: () => this.narrating.set(false) });
  }
  narrateSegment(d: DayRun, i: number) {
    const s = d.segments[i];
    this.narrating.set(true);
    this.api.narrate({ personaName: this.persona()!.name, bio: this.persona()!.bio, scene: `${s.label}. ${s.sceneDescription}`,
      thoughts: this.thoughtsFor(d.thoughts, s.start, s.end), memories: s.memories.map(m => ({ title: m.title, triggers: m.triggers })),
      facts: this.facts(s.memories.map(m => m.title)) }, d.runId, s.label)
      .subscribe({ next: a => { this.segmentNarration.set({ ...this.segmentNarration(), [i]: a }); this.narrating.set(false); this.loadHistory(); }, error: () => this.narrating.set(false) });
  }

  loadLearned() {
    if (this.learned() || this.selectedId() === 'custom') return;
    this.learnedStatus.set('Learning associations with the local embedding model…');
    this.api.learnedLinks(this.selectedId()).subscribe({
      next: r => { this.learned.set(r.links); this.learnedStatus.set(r.status); },
      error: () => this.learnedStatus.set('Could not load learned associations.'),
    });
  }

  // ---------- AI context ----------
  private brief(x: PersonaRun) {
    return {
      scene: x.sceneDescription, metrics: x.metrics,
      memoriesSurfaced: x.memoriesSurfaced.slice(0, 8).map(m => ({ title: m.title, seconds: Math.round(m.seconds), valence: m.valence, triggers: m.triggers })),
      topThemes: x.themes.slice(0, 8).map(t => ({ name: t.name, category: t.category, share: Math.round(t.share * 100) / 100 })),
      environmentFactors: x.factors.map(f => `${f.label}: ${f.detail}`),
    };
  }
  private base() { return { persona: this.persona()!.name, bio: this.persona()!.bio }; }
  private publishRun(r: PersonaRun, label: string) { this.state.aiContext.set({ label, payload: { scenarioName: label, ...this.base(), ...this.brief(r) } }); }
  private publishCompare(c: PersonaCompare, label: string) {
    this.state.aiContext.set({ label, payload: { scenarioName: label, ...this.base(), sceneA: this.brief(c.a), sceneB: this.brief(c.b), metrics: c.b.metrics } });
  }
  private publishDay(d: DayRun, label: string) {
    this.state.aiContext.set({ label, payload: { scenarioName: label, ...this.base(), metrics: d.metrics,
      partsOfTheDay: d.segments.map(s => ({ part: s.label, scene: s.sceneDescription, positive: Math.round(s.positiveShare * 100) + '%',
        negative: Math.round(s.negativeShare * 100) + '%', chemistry: Object.fromEntries(Object.entries(s.chemistry).map(([k, v]) => [k, Math.round(v * 100) / 100])),
        topThemes: s.themes.slice(0, 4).map(t => t.name), memories: s.memories.slice(0, 3).map(m => ({ title: m.title, triggers: m.triggers })) })) } });
  }
  askAi() {
    this.state.pendingQuestion.set(`Why did ${this.firstName()} think what they thought in this scene? Which memories came back and what triggered them, and how did the surroundings change their brain chemistry?`);
    this.state.tab.set('ask');
  }
  askAiDay() {
    this.state.pendingQuestion.set(`Walk me through ${this.firstName()}'s day: how did their mood and thoughts change from one part of the day to the next, and what carried over between parts?`);
    this.state.tab.set('ask');
  }

  // ---------- custom personas ----------
  loadFile(e: Event) {
    const file = (e.target as HTMLInputElement).files?.[0]; if (!file) return;
    file.text().then(text => {
      let parsed: any;
      try { parsed = JSON.parse(text); } catch { this.customErrors.set(['That file is not valid JSON.']); return; }
      this.api.validatePersona(parsed).subscribe(v => {
        if (!v.valid) { this.customErrors.set(v.errors); return; }
        this.customErrors.set(v.warnings.map(w => 'Note: ' + w));
        this.custom.set(parsed as Persona);
        this.selectCustom();
      });
    });
  }
  download() {
    const p = this.persona(); if (!p) return;
    const url = URL.createObjectURL(new Blob([JSON.stringify(p, null, 2)], { type: 'application/json' }));
    const a = document.createElement('a'); a.href = url; a.download = `${p.id || 'persona'}.json`; a.click(); URL.revokeObjectURL(url);
  }

  // ---------- view helpers ----------
  /** Illustrated faces for the sample personas (saved versions inherit their original's face). */
  private static readonly FACES: Record<string, string> = { maya: 'avatars/maya.svg', leo: 'avatars/leo.svg', harold: 'avatars/harold.svg' };
  avatar(id: string, baseId?: string | null) { return PersonaLabPage.FACES[id] ?? (baseId ? PersonaLabPage.FACES[baseId] : undefined) ?? null; }
  readonly selectedBaseId = computed(() => this.personas().find(p => p.id === this.selectedId())?.baseId ?? null);
  initials(n: string) { return n.split(/\s+/).map(s => s[0]).join('').slice(0, 2).toUpperCase(); }
  vc(v: number) { return valenceColor(v); }
  cat(c: string) { return CATEGORY[c] ?? CATEGORY['topic']; }
  clock(h: number) { const hh = Math.floor(h), mm = Math.round((h - hh) * 60); return `${String(hh).padStart(2, '0')}:${String(mm).padStart(2, '0')}`; }
  placeName(id: string | null) { return this.persona()?.places.find(p => p.id === id)?.name ?? 'Unspecified place'; }
  sceneTail(desc: string) { const i = desc.indexOf(' — '); return i >= 0 ? desc.slice(i + 3) : desc; }
  eventText(e: { t: number; type: string; concept: string; strength: number }) { return e.type === 'threat' ? `a sustained sense of threat (${e.strength})` : `“${e.concept}” at ${e.t} s`; }
  maxShare(themes: { share: number }[]) { return Math.max(...themes.map(t => t.share), 0.01); }
  deltaList(d: Record<string, number>) { return Object.entries(d).filter(([, v]) => Math.abs(v) >= 0.005).map(([k, v]) => ({ k, v })); }
  metricCards(r: PersonaRun) {
    return PMETRICS.filter(m => r.metrics[m.key] !== null && r.metrics[m.key] !== undefined)
      .filter(m => !(m.key === 'mindWanderingCaughtPerMin' && !r.metrics[m.key]))
      .map(m => ({ ...m, value: fmtMetric(r.metrics[m.key] as number, m.fmt) }));
  }
  chem(nm: Record<string, number[]>): Series[] {
    return this.chemKeys.filter(k => nm[k]).map((k, i) => ({ name: k, values: nm[k], color: PALETTE[i] }));
  }
  daySpans(d: DayRun) { return d.segments.filter((_, i) => i % 2 === 1).map(s => ({ start: s.start, end: s.end, color: '#8a97a8' })); }
  compareRows(c: PersonaCompare) {
    return PMETRICS.map(m => {
      const a = c.a.metrics[m.key] as number | null, b = c.b.metrics[m.key] as number | null;
      if (!a && !b) return null;
      const d = (b ?? 0) - (a ?? 0);
      const dText = m.fmt === 'pct' ? `${d > 0 ? '+' : ''}${Math.round(d * 100)} pts` : `${d > 0 ? '+' : ''}${d.toFixed(2)}`;
      const tone = Math.abs(d) < 0.005 || !m.better ? '' : (d > 0) === (m.better === 'up') ? 'good' : 'bad';
      return { key: m.key, label: m.label, hint: m.hint, a: fmtMetric(a, m.fmt), b: fmtMetric(b, m.fmt), d, dText, tone };
    }).filter((x): x is NonNullable<typeof x> => x !== null);
  }
  diffSummary(c: PersonaCompare) {
    const pts = (k: string) => Math.round((c.delta[k] ?? 0) * 100);
    const parts: string[] = [];
    const pos = pts('positiveFraction'), rum = pts('ruminationIndex'), mem = pts('memoryShare');
    if (Math.abs(pos) >= 5) parts.push(`positive thought ${pos > 0 ? 'rises' : 'falls'} by ${Math.abs(pos)} points`);
    if (Math.abs(rum) >= 5) parts.push(`rumination ${rum > 0 ? 'rises' : 'falls'} by ${Math.abs(rum)} points`);
    if (Math.abs(mem) >= 5) parts.push(`time in memories ${mem > 0 ? 'rises' : 'falls'} by ${Math.abs(mem)} points`);
    const newMem = c.memoriesOnlyInB.slice(0, 3);
    let s = `Going from “${c.labelA}” to “${c.labelB}”, ` + (parts.length ? parts.join(', ') : 'the overall tone barely changes') + '.';
    if (newMem.length) s += ` New memories surface: ${newMem.join('; ')}.`;
    if (c.memoriesOnlyInA.length) s += ` No longer on their mind: ${c.memoriesOnlyInA.slice(0, 3).join('; ')}.`;
    return s;
  }
}
