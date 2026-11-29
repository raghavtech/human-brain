import { Component, inject } from '@angular/core';
import { AppState } from './core/state';
import { SimulatePage } from './pages/simulate';
import { PersonaLabPage } from './pages/persona-lab';
import { ComparePage } from './pages/compare';
import { ExperimentsPage } from './pages/experiments';
import { AskPage } from './pages/ask';
import { BlueprintPage } from './pages/blueprint';

@Component({
  selector: 'app-root',
  imports: [PersonaLabPage, SimulatePage, ComparePage, ExperimentsPage, AskPage, BlueprintPage],
  template: `
    <header>
      <div class="brand"><span class="logo">◉</span> NeuroSim <span class="tag">multi-scale brain emulation lab</span></div>
      <nav class="tabs">
        @for (t of tabs; track t.id) { <button [class.active]="state.tab() === t.id" (click)="state.tab.set(t.id)">{{ t.label }}</button> }
      </nav>
    </header>
    <main>
      <!-- pages stay mounted so results survive tab switches -->
      <page-persona-lab [hidden]="state.tab() !== 'persona'" />
      <page-simulate [hidden]="state.tab() !== 'simulate'" />
      <page-compare [hidden]="state.tab() !== 'compare'" />
      <page-experiments [hidden]="state.tab() !== 'experiments'" />
      <page-ask [hidden]="state.tab() !== 'ask'" />
      <page-blueprint [hidden]="state.tab() !== 'blueprint'" />
    </main>
    <footer>Research and education tool. Simplified models; not medical advice.</footer>
  `,
  styleUrl: './app.css',
})
export class App {
  readonly state = inject(AppState);
  readonly tabs = [
    { id: 'persona', label: 'Persona Lab' }, { id: 'simulate', label: 'Brain states' }, { id: 'compare', label: 'Compare' }, { id: 'experiments', label: 'Experiments' },
    { id: 'ask', label: 'Ask AI' }, { id: 'blueprint', label: 'Blueprint' },
  ] as const;
}
