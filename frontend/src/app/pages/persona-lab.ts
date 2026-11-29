import { Component, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { Api, Persona, PersonaCompare, PersonaRun, PersonaSummary, Scene } from '../core/api';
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
const PMETRICS = [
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
        @for (p of personas(); track p.id) {
          <button class="person-card" [class.on]="selectedId() === p.id" (click)="choose(p.id)">
            <span class="avatar">{{ initials(p.name) }}</span>
            <span><b>{{ p.name }}</b><small>{{ p.age }} · {{ p.occupation }}</small></span>
          </button>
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
        <p class="note">Fictional person. Results show plausible thought dynamics under known mechanisms, not predictions about anyone real.</p>
      }
    </aside>

    <!-- ================= scene ================= -->
    <section class="main">
      <div class="panel scene">
        <div class="head-row">
          <h3>2 · Set their world</h3>
          <div class="modes">
            <label class="check"><input type="checkbox" [checked]="compareMode()" (change)="compareMode.set(!compareMode())" /> Compare two scenes</label>
            @if (compareMode()) {
              <div class="ab"><button [class.on]="editing() === 'A'" (click)="editing.set('A')">Scene A</button><button [class.on]="editing() === 'B'" (click)="editing.set('B')">Scene B</button></div>
              <button class="link" (click)="copyAtoB()">Copy A → B</button>
            }
          </div>
        </div>
        @if (persona(); as p) {
          <div class="presets">
            <span class="lbl">Presets</span>
            @for (s of p.scenes; track s.name) { <button class="chip" (click)="applyPreset(s.scene, s.name)" [title]="s.description">{{ s.name }}</button> }
          </div>
          <div class="grid">
            <label class="f">Where
              <select [value]="scene().location ?? ''" (change)="patch({ location: $any($event.target).value || null })">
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
                @for (x of p.people; track x.id) {
                  <button class="chip" [class.on]="scene().people.includes(x.id)" (click)="togglePerson(x.id)">{{ x.name }}</button>
                }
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
          @if (scene().events?.length) { <div class="events-note">This preset also includes {{ scene().events!.length }} timed moment(s), e.g. {{ eventText(scene().events![0]) }}.</div> }
          <div class="run-row">
            <label class="f dur">Duration
              <select (change)="duration.set(+$any($event.target).value)">
                @for (d of [30, 60, 90, 120]; track d) { <option [value]="d" [selected]="duration() === d">{{ d }} s</option> }
              </select>
            </label>
            <button class="primary" (click)="run()" [disabled]="loading()">{{ loading() ? 'Thinking…' : compareMode() ? '▶ Run both scenes' : '▶ Run' }}</button>
            @if (error()) { <span class="error">{{ error() }}</span> }
          </div>
        }
      </div>

      <!-- ================= single result ================= -->
      @if (!compareMode() && result(); as r) {
        <div class="panel">
          <div class="head-row">
            <div><h3>3 · What {{ firstName() }} thinks</h3><div class="scene-desc">{{ r.sceneDescription }}</div></div>
            <button (click)="askAi()">Ask the AI why →</button>
          </div>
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
                <div class="mem-top"><span class="vbar" [style.background]="vc(m.valence)"></span><b>{{ m.title }}</b>
                  <span class="muted">{{ m.seconds | number: '1.0-1' }} s · {{ m.times }}×</span></div>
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
                <div class="tbar"><div [style.width.%]="t.share * 100 / maxShare(r)" [style.background]="vc(t.valence)"></div></div>
                <b>{{ t.share * 100 | number: '1.0-0' }}%</b></div>
            }
          </div>
        </div>
        <div class="two">
          <div class="panel">
            <h4>How the surroundings acted</h4>
            @for (f of r.factors; track f.label) {
              <div class="factor"><b>{{ f.label }}</b> <span>{{ f.detail }}</span>
                <div>@for (d of deltaList(f.deltas); track d.k) { <span class="delta" [class.up]="d.v > 0" [class.down]="d.v < 0">{{ d.k }} {{ d.v > 0 ? '+' : '' }}{{ d.v | number: '1.2-2' }}</span> }</div>
              </div>
            }
            @if (r.warnings.length) { <div class="note">@for (w of r.warnings; track w) { <div>⚠ {{ w }}</div> }</div> }
          </div>
          <div class="panel">
            <h4>Brain chemistry over the minute</h4>
            <line-chart [series]="chem(r)" [x]="r.time" [height]="220" />
          </div>
        </div>
      }

      <!-- ================= comparison ================= -->
      @if (compareMode() && comparison(); as c) {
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
                    <div class="tbar"><div [style.width.%]="t.share * 100 / maxShare(side.r)" [style.background]="vc(t.valence)"></div></div><b>{{ t.share * 100 | number: '1.0-0' }}%</b></div>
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

      @if (!result() && !comparison() && !loading()) {
        <div class="panel empty">
          <h2>See a person's thoughts form, then change their world</h2>
          <p>Pick a person, choose a preset or build a scene (where they are, who's with them, the season, the weather, what they're eating, how they slept) and run it.
            You'll see their stream of thought, which memories came back and why, and how the surroundings shifted their brain chemistry.
            Turn on <b>Compare two scenes</b>, copy A to B, change one thing, and see exactly what that one change did to their mind.</p>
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
    .avatar.custom { background: #b07aa1; }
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
    .main { display: flex; flex-direction: column; gap: 16px; min-width: 0; }
    .head-row { display: flex; justify-content: space-between; align-items: center; gap: 10px; flex-wrap: wrap; }
    .modes { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
    .check { font-size: 13px; display: flex; gap: 6px; align-items: center; }
    .ab { display: flex; } .ab button { border-radius: 0; } .ab button:first-child { border-radius: 8px 0 0 8px; } .ab button:last-child { border-radius: 0 8px 8px 0; }
    .ab button.on, .seg button.on, .chip.on { background: var(--accent); border-color: var(--accent); color: #fff; }
    .presets { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; margin: 6px 0 12px; } .lbl { font-size: 12px; color: var(--muted); margin-right: 4px; }
    .chip { font-size: 12px; border-radius: 14px; padding: 3px 10px; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 10px 18px; }
    .f { display: flex; flex-direction: column; gap: 4px; font-size: 12px; color: var(--muted); } .f b { color: var(--text); font-weight: 600; }
    .f.wide { grid-column: 1 / -1; } .f select { width: 100%; } .checkf { flex-direction: row; align-items: center; gap: 6px; color: var(--text); }
    .chips { display: flex; flex-wrap: wrap; gap: 6px; }
    .seg { display: flex; flex-wrap: wrap; gap: 4px; } .seg button { font-size: 12px; padding: 4px 9px; text-transform: capitalize; }
    .events-note { font-size: 12px; color: var(--muted); margin-top: 8px; }
    .run-row { display: flex; align-items: flex-end; gap: 12px; margin-top: 14px; } .dur { width: 110px; }
    .scene-desc { font-size: 12.5px; color: var(--muted); }
    h4 { font-size: 12px; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); margin: 14px 0 6px; }
    .metrics { display: grid; grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); gap: 8px; margin-top: 10px; }
    .metric { background: var(--surface-2); border-radius: 8px; padding: 8px 10px; } .m-label { font-size: 11px; color: var(--muted); } .m-val { font-size: 19px; font-weight: 600; font-variant-numeric: tabular-nums; }
    .chain { display: flex; flex-wrap: wrap; gap: 4px 2px; align-items: center; margin-top: 10px; max-height: 200px; overflow: auto; padding: 4px; }
    .chain.small { max-height: 140px; }
    .link-chip { font-size: 12px; border: 1px solid; border-radius: 12px; padding: 1px 8px 1px 6px; display: inline-flex; align-items: center; gap: 5px; background: var(--surface); }
    .link-chip i, .legend i, .tname i { width: 7px; height: 7px; border-radius: 50%; display: inline-block; flex: none; }
    .arrow { color: var(--muted); font-size: 11px; }
    .legend { display: flex; flex-wrap: wrap; gap: 10px; font-size: 11px; color: var(--muted); margin-top: 6px; } .legend span { display: inline-flex; gap: 4px; align-items: center; }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; } @media (max-width: 1300px) { .two { grid-template-columns: 1fr; } }
    .mem { padding: 8px 0; border-bottom: 1px solid var(--grid); } .mem-top { display: flex; gap: 8px; align-items: center; font-size: 13px; } .mem-top .muted { margin-left: auto; font-size: 12px; white-space: nowrap; }
    .vbar { width: 4px; height: 16px; border-radius: 2px; flex: none; }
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
    .empty { color: var(--muted); } .empty h2 { color: var(--text); }
    .error { color: var(--neg); font-size: 12px; }
  `],
})
export class PersonaLabPage {
  private api = inject(Api);
  private state = inject(AppState);
  readonly seasons = SEASONS; readonly weather = WEATHER; readonly activities = ACTIVITIES;
  readonly legend = ['person', 'place', 'memory', 'food', 'worry', 'hope', 'body', 'environment', 'work'].map(k => CATEGORY[k]);

  readonly personas = signal<PersonaSummary[]>([]);
  readonly selectedId = signal<string>('');
  readonly persona = signal<Persona | null>(null);
  readonly custom = signal<Persona | null>(null);
  readonly customErrors = signal<string[]>([]);
  readonly sceneA = signal<Scene>(blankScene());
  readonly sceneB = signal<Scene>(blankScene());
  readonly labelA = signal('Scene A');
  readonly labelB = signal('Scene B');
  readonly editing = signal<'A' | 'B'>('A');
  readonly compareMode = signal(false);
  readonly duration = signal(60);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly result = signal<PersonaRun | null>(null);
  readonly comparison = signal<PersonaCompare | null>(null);

  readonly scene = computed(() => this.compareMode() && this.editing() === 'B' ? this.sceneB() : this.sceneA());
  readonly firstName = computed(() => (this.persona()?.name ?? '').split(' ')[0]);
  readonly traitRows = computed(() => {
    const t = this.persona()?.personality ?? {};
    return [['openness', 'Openness'], ['conscientiousness', 'Conscientiousness'], ['extraversion', 'Extraversion'],
      ['agreeableness', 'Agreeableness'], ['neuroticism', 'Neuroticism'], ['mindfulness', 'Mindfulness']]
      .map(([k, label]) => ({ k, label, v: t[k] ?? (k === 'mindfulness' ? 0 : 0.5) }));
  });

  constructor() {
    // deep links: ?persona=maya&preset=0&run   or   ?persona=maya&preset=0&compare=1&run
    const q = new URLSearchParams(location.search);
    this.api.personas().subscribe(ps => {
      this.personas.set(ps);
      if (!ps.length) return;
      const wanted = ps.find(p => p.id === q.get('persona'))?.id ?? ps.find(p => p.id === 'maya')?.id ?? ps[0].id;
      this.choose(wanted, () => {
        const p = this.persona()!;
        const a = p.scenes?.[+(q.get('preset') ?? -1)];
        if (a) this.applyPreset(a.scene, a.name);
        const b = q.has('compare') ? p.scenes?.[+(q.get('compare') ?? -1)] : undefined;
        if (b) { this.compareMode.set(true); this.editing.set('B'); this.applyPreset(b.scene, b.name); this.editing.set('A'); }
        if (q.has('run')) this.run();
      });
    });
  }

  choose(id: string, then?: () => void) {
    this.selectedId.set(id);
    this.result.set(null); this.comparison.set(null);
    this.api.persona(id).subscribe(p => { this.setPersona(p); then?.(); });
  }
  selectCustom() { const c = this.custom(); if (c) { this.selectedId.set('custom'); this.result.set(null); this.comparison.set(null); this.setPersona(c); } }
  private setPersona(p: Persona) {
    this.persona.set(p);
    const first = p.scenes?.[0];
    this.sceneA.set({ ...blankScene(), ...(first?.scene ?? {}) }); this.labelA.set(first?.name ?? 'Scene A');
    const second = p.scenes?.[1];
    this.sceneB.set({ ...blankScene(), ...(second?.scene ?? first?.scene ?? {}) }); this.labelB.set(second?.name ?? 'Scene B');
  }

  patch(p: Partial<Scene>) {
    const target = this.compareMode() && this.editing() === 'B' ? this.sceneB : this.sceneA;
    target.set({ ...target(), ...p, events: p.events ?? target().events });
    (this.compareMode() && this.editing() === 'B' ? this.labelB : this.labelA).set('Custom scene');
  }
  togglePerson(id: string) {
    const ps = this.scene().people;
    this.patch({ people: ps.includes(id) ? ps.filter(x => x !== id) : [...ps, id] });
  }
  applyPreset(s: Scene, name: string) {
    const v = { ...blankScene(), ...s };
    if (this.compareMode() && this.editing() === 'B') { this.sceneB.set(v); this.labelB.set(name); } else { this.sceneA.set(v); this.labelA.set(name); }
  }
  copyAtoB() { this.sceneB.set({ ...this.sceneA(), people: [...this.sceneA().people] }); this.labelB.set(this.labelA() + ' (edited)'); this.editing.set('B'); }

  private who() { return this.selectedId() === 'custom' ? { persona: this.custom()! } : { personaId: this.selectedId() }; }

  run() {
    if (!this.persona()) return;
    this.loading.set(true); this.error.set(null);
    const fail = (e: any) => { this.error.set(e?.error?.message ?? e?.message ?? 'Run failed — is the backend running?'); this.loading.set(false); };
    if (this.compareMode()) {
      this.api.comparePersona(this.who(), this.sceneA(), this.sceneB(), this.labelA(), this.labelB(), this.duration(), 7).subscribe({
        next: c => { this.comparison.set(c); this.loading.set(false); this.publish(c.b, `${this.persona()!.name}: ${c.labelA} vs ${c.labelB}`, c); },
        error: fail,
      });
    } else {
      this.api.simulatePersona(this.who(), this.sceneA(), this.duration(), 7).subscribe({
        next: r => { this.result.set(r); this.loading.set(false); this.publish(r, `${this.persona()!.name}: ${this.labelA()}`); },
        error: fail,
      });
    }
  }

  /** Give the AI tab a compact, explainable summary of this run. */
  private publish(r: PersonaRun, label: string, c?: PersonaCompare) {
    const brief = (x: PersonaRun) => ({
      scene: x.sceneDescription, metrics: x.metrics,
      memoriesSurfaced: x.memoriesSurfaced.slice(0, 8).map(m => ({ title: m.title, seconds: Math.round(m.seconds), valence: m.valence, triggers: m.triggers })),
      topThemes: x.themes.slice(0, 8).map(t => ({ name: t.name, category: t.category, share: Math.round(t.share * 100) / 100 })),
      environmentFactors: x.factors.map(f => `${f.label}: ${f.detail}`),
    });
    const payload: Record<string, unknown> = c
      ? { scenarioName: label, persona: this.persona()!.name, bio: this.persona()!.bio, sceneA: brief(c.a), sceneB: brief(c.b), metrics: c.b.metrics }
      : { scenarioName: label, persona: this.persona()!.name, bio: this.persona()!.bio, ...brief(r) };
    this.state.aiContext.set({ label, payload });
  }

  askAi() {
    this.state.pendingQuestion.set(`Why did ${this.firstName()} think what they thought in this scene? Which memories came back and what triggered them, and how did the surroundings change their brain chemistry?`);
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
  initials(n: string) { return n.split(/\s+/).map(s => s[0]).join('').slice(0, 2).toUpperCase(); }
  vc(v: number) { return valenceColor(v); }
  cat(c: string) { return CATEGORY[c] ?? CATEGORY['topic']; }
  clock(h: number) { const hh = Math.floor(h), mm = Math.round((h - hh) * 60); return `${String(hh).padStart(2, '0')}:${String(mm).padStart(2, '0')}`; }
  eventText(e: { t: number; type: string; concept: string; strength: number }) { return e.type === 'threat' ? `a sustained sense of threat (${e.strength})` : `“${e.concept}” at ${e.t} s`; }
  maxShare(r: PersonaRun) { return Math.max(...r.themes.map(t => t.share), 0.01) ; }
  deltaList(d: Record<string, number>) { return Object.entries(d).filter(([, v]) => Math.abs(v) >= 0.005).map(([k, v]) => ({ k, v })); }
  metricCards(r: PersonaRun) {
    return PMETRICS.filter(m => r.metrics[m.key] !== null && r.metrics[m.key] !== undefined)
      .filter(m => !(m.key === 'mindWanderingCaughtPerMin' && !r.metrics[m.key]))
      .map(m => ({ ...m, value: fmtMetric(r.metrics[m.key] as number, m.fmt) }));
  }
  chem(r: PersonaRun): Series[] {
    return ['serotonin', 'dopamine', 'norepinephrine', 'cortisol', 'adenosine']
      .filter(k => r.neuromodulators[k]).map((k, i) => ({ name: k, values: r.neuromodulators[k], color: PALETTE[i] }));
  }
  compareRows(c: PersonaCompare) {
    return PMETRICS.map(m => {
      const a = c.a.metrics[m.key] as number | null, b = c.b.metrics[m.key] as number | null;
      if ((a === null || a === undefined) && (b === null || b === undefined)) return null;
      const d = (b ?? 0) - (a ?? 0);
      const dText = m.fmt === 'pct' ? `${d > 0 ? '+' : ''}${Math.round(d * 100)} pts` : `${d > 0 ? '+' : ''}${d.toFixed(2)}`;
      if (!a && !b) return null;                    // nothing to compare (e.g. no meditation in either scene)
      const better = (m as { better?: string }).better;
      const tone = Math.abs(d) < 0.005 || !better ? '' : (d > 0) === (better === 'up') ? 'good' : 'bad';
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
