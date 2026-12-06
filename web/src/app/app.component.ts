import { Component, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { ownerId, setOwnerId } from './api.service';
import { Theme, applyTheme, loadTheme } from './theme';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, FormsModule],
  template: `
    <header class="top">
      <a class="brand" routerLink="/">JAR Reconstruction</a>
      <nav>
        <a routerLink="/" routerLinkActive="on" [routerLinkActiveOptions]="{exact:true}">New job</a>
        <a routerLink="/jobs" routerLinkActive="on">Jobs</a>
        <a routerLink="/compare" routerLinkActive="on">Compare</a>
      </nav>
      <label class="owner">Theme
        <select [ngModel]="theme()" (ngModelChange)="setTheme($event)" aria-label="Colour theme">
          <option value="system">System</option><option value="light">Light</option><option value="dark">Dark</option>
        </select>
      </label>
      <label class="owner">User
        <input [ngModel]="owner()" (change)="save($any($event.target).value)" aria-label="Owner id" />
      </label>
    </header>
    <main><router-outlet /></main>
  `
})
export class AppComponent {
  owner = signal(ownerId());
  theme = signal<Theme>(loadTheme());
  constructor() { applyTheme(this.theme()); }
  setTheme(t: Theme) { this.theme.set(t); applyTheme(t); }
  save(v: string) { setOwnerId(v); this.owner.set(ownerId()); }
}
