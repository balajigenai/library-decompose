import { Component, Input, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, RenameMapping, RenamePlan, errorText } from './api.service';
import { BadgeComponent } from './badge.component';

interface Row { from: string; to: string; }

/** Local package/class rename: edit or load a mapping, preview the plan (dry run), apply to a copy and download it. No Git involved. */
@Component({
  selector: 'app-rename',
  standalone: true,
  imports: [FormsModule, BadgeComponent],
  template: `
    <div class="card">
      <h3>Rename packages and classes</h3>
      <p class="small">Define a mapping, preview what would change, then apply it. The original project is never modified: the result is a separate
        <span class="mono">renamed.zip</span>. Package renames also update strings and text resources (XML, properties, spring.factories).
        Class renames change the simple name only where it certainly refers to that class; strings and comments are reported, not changed.</p>

      <h4>Packages</h4>
      @for (r of packages(); track $index) {
        <div class="row-actions">
          <input [(ngModel)]="r.from" placeholder="com.vendor.old" aria-label="Old package" />
          <span>→</span>
          <input [(ngModel)]="r.to" placeholder="com.mycompany.neu" aria-label="New package" />
          <button (click)="remove(packages, $index)" aria-label="Remove row">✕</button>
        </div>
      }
      <button (click)="add(packages)">+ Package</button>

      <h4>Classes (top-level, fully qualified original name → new simple name)</h4>
      @for (r of classes(); track $index) {
        <div class="row-actions">
          <input [(ngModel)]="r.from" placeholder="com.vendor.old.Foo" aria-label="Old class" />
          <span>→</span>
          <input [(ngModel)]="r.to" placeholder="Widget" aria-label="New class name" />
          <button (click)="remove(classes, $index)" aria-label="Remove row">✕</button>
        </div>
        @if (r.to.includes('.')) {
          <p class="err small" role="alert">Enter the new simple name only (for example {{ r.to.split('.').pop() }}). The package is changed by a package rename.</p>
        }
      }
      <button (click)="add(classes)">+ Class</button>

      <div class="row-actions" style="margin-top:12px">
        <label class="small">Load mapping file (.json) <input type="file" accept=".json,application/json" (change)="load($event)" /></label>
        <button (click)="save()">Save mapping (.json)</button>
      </div>
      <div class="row-actions">
        <button class="primary" (click)="preview()" [disabled]="busy()">Preview (dry run)</button>
        <label class="small"><input type="checkbox" [(ngModel)]="verify" /> also rebuild with Maven after applying (can take minutes)</label>
        <button (click)="apply()" [disabled]="busy() || !previewed()">Apply to a copy</button>
      </div>
      @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
    </div>

    @if (plan(); as p) {
      <div class="card">
        <h3>{{ p.applied ? 'Applied' : 'Preview' }}
          <app-badge [value]="p.ok ? 'OK' : 'CONFLICTS'" /></h3>
        @if (p.auto) { <p class="note small">Applied automatically after the job, using the rename mapping chosen at upload.</p> }
        <p class="small">{{ p.movedFiles }} file(s) moved, {{ p.changedFiles }} file(s) edited, {{ p.replacements }} replacement(s).</p>
        @if (p.packagesAffected?.length) {
          <p class="small">{{ p.packagesAffected!.length }} package(s) change, {{ p.classesChanged ?? 0 }} class(es) get a new fully qualified name:</p>
          <ul class="small mono">@for (k of p.packagesAffected; track k) { <li>{{ k }}</li> }</ul>
        }
        @if (p.conflicts.length) {
          <p class="err">Conflicts (nothing can be applied until they are resolved):</p>
          <ul>@for (c of p.conflicts; track $index) { <li>{{ c }}</li> }</ul>
        }
        @if (p.warnings.length) {
          <p class="note">Review these by hand:</p>
          <ul class="small">@for (w of p.warnings; track $index) { <li>{{ w }}</li> }</ul>
        }
        @if (p.moves.length) {
          <table class="tbl"><thead><tr><th>Moved from</th><th>Moved to</th></tr></thead>
            <tbody>@for (m of p.moves; track m.from) { <tr><td class="mono small">{{ m.from }}</td><td class="mono small">{{ m.to }}</td></tr> }</tbody></table>
        }
        @if (p.changes.length) {
          <table class="tbl"><thead><tr><th>Edited file</th><th>Replacements</th></tr></thead>
            <tbody>@for (c of p.changes; track c.path) { <tr><td class="mono small">{{ c.path }}</td><td>{{ c.replacements }}</td></tr> }</tbody></table>
        }
        @if (p.verification; as v) {
          <p class="small">Rebuild: <app-badge [value]="v.status === 'SUCCESS' ? 'SUCCESS' : 'FAILED'" /> {{ v.status }}
            @if (v.errors) { ({{ v.errors }} compile error(s)) } — {{ v.note }}</p>
        }
        @if (p.applied) {
          <div class="row-actions">
            <button class="primary" (click)="download()">Download renamed project (.zip)</button>
            <button (click)="downloadRetrace()" title="Old name to new name for every renamed class, for reading old stack traces and logs">Download name list (.txt)</button>
          </div>
        }
      </div>
    }
  `
})
export class RenameComponent implements OnInit {
  @Input({ required: true }) jobId = '';
  packages = signal<Row[]>([{ from: '', to: '' }]);
  classes = signal<Row[]>([]);
  plan = signal<RenamePlan | null>(null);
  previewed = signal(false);
  busy = signal(false);
  error = signal('');
  verify = false;

  constructor(private api: ApiService) {}

  /** A rename chosen at upload has already run: show its result. 404 just means nothing has been run yet. */
  ngOnInit() {
    this.api.renameStoredPlan(this.jobId).subscribe({ next: p => this.plan.set(p), error: () => {} });
  }

  add(list: typeof this.packages) { list.update(l => [...l, { from: '', to: '' }]); }
  remove(list: typeof this.packages, i: number) { list.update(l => l.filter((_, k) => k !== i)); this.previewed.set(false); }

  mapping(): RenameMapping {
    const clean = (l: Row[]) => l.map(r => ({ from: r.from.trim(), to: r.to.trim() })).filter(r => r.from || r.to);
    return { packages: clean(this.packages()), classes: clean(this.classes()) };
  }

  preview() {
    this.busy.set(true); this.error.set('');
    this.api.renamePreview(this.jobId, this.mapping()).subscribe({
      next: p => { this.plan.set(p); this.previewed.set(p.ok); this.busy.set(false); },
      error: e => { this.error.set(errorText(e)); this.busy.set(false); }
    });
  }

  apply() {
    this.busy.set(true); this.error.set('');
    this.api.renameApply(this.jobId, this.mapping(), this.verify).subscribe({
      next: p => { this.plan.set(p); this.busy.set(false); },
      error: e => { this.error.set(errorText(e)); this.busy.set(false); }
    });
  }

  download() {
    this.api.renameDownload(this.jobId).subscribe({
      next: blob => this.save$(blob, `${this.jobId}-renamed.zip`),
      error: e => this.error.set(errorText(e))
    });
  }

  downloadRetrace() {
    this.api.renameRetrace(this.jobId).subscribe({
      next: blob => this.save$(blob, `${this.jobId}-rename-retrace.txt`),
      error: e => this.error.set(errorText(e))
    });
  }

  save() {
    this.save$(new Blob([JSON.stringify(this.mapping(), null, 2)], { type: 'application/json' }), 'rename-mapping.json');
  }

  load(ev: Event) {
    const f = (ev.target as HTMLInputElement).files?.[0];
    if (!f) return;
    f.text().then(t => {
      try {
        const m = JSON.parse(t) as Partial<RenameMapping>;
        this.packages.set((m.packages ?? []).map(r => ({ from: String(r.from ?? ''), to: String(r.to ?? '') })));
        this.classes.set((m.classes ?? []).map(r => ({ from: String(r.from ?? ''), to: String(r.to ?? '') })));
        this.previewed.set(false); this.plan.set(null); this.error.set('');
      } catch { this.error.set('That file is not valid JSON.'); }
    });
  }

  private save$(blob: Blob, name: string) {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = name; a.click();
    URL.revokeObjectURL(url);
  }
}
