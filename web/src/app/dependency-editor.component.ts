import { Component, EventEmitter, Input, OnChanges, OnInit, Output, SimpleChanges, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, DependencyItem, DependencyOverride, errorText } from './api.service';

/** One editable correction. Empty strings stand for "not set" until the list is sent. */
export interface EditorRow {
  action: 'PIN' | 'EXCLUDE'; groupId: string; artifactId: string; version: string; replacesGroupId: string; replacesArtifactId: string;
}

const NAME = /^[A-Za-z0-9_.-]{1,128}$/;
const VERSION = /^[A-Za-z0-9_.+-]{1,64}$/;
export const MAX_CORRECTIONS = 200;

/** The first problem with a row, in the same terms the server uses; null when the row is fine. */
export function rowProblem(r: EditorRow): string | null {
  const a = r.artifactId.trim(), g = r.groupId.trim(), v = r.version.trim();
  if (!a) return 'Artifact is required';
  if (!NAME.test(a)) return 'Artifact may only contain letters, digits, dot, dash and underscore';
  if (g && !NAME.test(g)) return 'Group may only contain letters, digits, dot, dash and underscore';
  if (r.action === 'PIN') {
    if (!g) return 'Group is required';
    if (!v) return 'Version is required';
    if (!VERSION.test(v)) return 'Version may only contain letters, digits, dot, dash, plus and underscore';
  }
  return null;
}

export function toOverride(r: EditorRow): DependencyOverride {
  const n = (s: string) => s.trim() || null;
  return {
    action: r.action, groupId: n(r.groupId), artifactId: n(r.artifactId), version: r.action === 'PIN' ? n(r.version) : null,
    replacesGroupId: n(r.replacesGroupId), replacesArtifactId: n(r.replacesArtifactId)
  };
}

export function fromOverride(o: DependencyOverride): EditorRow {
  return {
    action: o.action, groupId: o.groupId ?? '', artifactId: o.artifactId ?? '', version: o.version ?? '',
    replacesGroupId: o.replacesGroupId ?? '', replacesArtifactId: o.replacesArtifactId ?? ''
  };
}

/** A correction that starts from a listed dependency: keep its coordinates, remember which entry it replaces. */
export function rowFromItem(x: DependencyItem): EditorRow {
  return {
    action: 'PIN', groupId: x.groupId ?? '', artifactId: x.artifactId ?? '', version: x.version ?? '',
    replacesGroupId: x.groupId && x.artifactId ? '' : (x.groupId ?? ''), replacesArtifactId: x.groupId && x.artifactId ? '' : (x.artifactId ?? '')
  };
}

/**
 * Corrections for a job's dependencies: give a dependency fixed coordinates, add one, or leave one out. They are saved with the job
 * and used by the next run; nothing is downloaded, so a corrected dependency only resolves if it is already in the approved repository.
 */
@Component({
  selector: 'app-dependency-editor',
  standalone: true,
  imports: [FormsModule],
  template: `
    <section class="card dep-editor" aria-labelledby="dep-editor-title">
      <h3 id="dep-editor-title">Edit dependencies</h3>
      <p class="small">Corrections are saved with this job and used by the re-run. Nothing is downloaded: a dependency only resolves if it is already
        in the approved local repository. A wrong coordinate can make the result worse, and the previous-run comparison shows the effect.</p>
      @if (loading()) { <p class="muted">Loading saved corrections…</p> }
      @for (r of rows(); track $index) {
        <fieldset class="dep-row">
          <legend class="small">Correction {{ $index + 1 }}@if (r.replacesArtifactId) { <span class="muted"> · replaces {{ r.replacesGroupId || '?' }}:{{ r.replacesArtifactId }}</span> }</legend>
          <label>Action
            <select [(ngModel)]="r.action" [attr.aria-label]="'Action for correction ' + ($index + 1)">
              <option value="PIN">Use these coordinates</option>
              <option value="EXCLUDE">Leave out of the pom</option>
            </select>
          </label>
          <label>Group <input [(ngModel)]="r.groupId" placeholder="org.example" autocomplete="off" spellcheck="false" [attr.aria-label]="'Group for correction ' + ($index + 1)" /></label>
          <label>Artifact <input [(ngModel)]="r.artifactId" placeholder="example-lib" autocomplete="off" spellcheck="false" [attr.aria-label]="'Artifact for correction ' + ($index + 1)" /></label>
          <label>Version <input [(ngModel)]="r.version" placeholder="1.2.3" autocomplete="off" spellcheck="false" [disabled]="r.action === 'EXCLUDE'" [attr.aria-label]="'Version for correction ' + ($index + 1)" /></label>
          <button type="button" (click)="remove($index)" [attr.aria-label]="'Remove correction ' + ($index + 1)">Remove</button>
          @if (problem(r); as p) { <p class="err small" role="alert">{{ p }}</p> }
        </fieldset>
      } @empty { @if (!loading()) { <p class="muted">No corrections yet. Use Edit on a dependency in the table, or add one.</p> } }
      @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
      <div class="row-actions">
        <button type="button" (click)="add()" [disabled]="rows().length >= max">Add dependency</button>
        <button type="button" class="primary" (click)="saveAndRerun()" [disabled]="busy() || loading() || !valid()">Save and re-run</button>
        <button type="button" (click)="cancel.emit()" [disabled]="busy()">Cancel</button>
      </div>
      @if (!rows().length && !loading()) { <p class="small muted">Saving with no corrections clears any earlier ones and re-runs the job.</p> }
    </section>
  `,
  styles: [`
    .dep-row { display:grid; grid-template-columns:repeat(auto-fit, minmax(170px, 1fr)); gap:8px 12px; align-items:end; border:1px solid var(--line); border-radius:6px; padding:8px 12px; margin:8px 0; }
    .dep-row legend { padding:0 4px; } .dep-row .err { grid-column:1 / -1; margin:0; }
  `]
})
export class DependencyEditorComponent implements OnInit, OnChanges {
  @Input({ required: true }) jobId = '';
  /** A listed dependency to start a correction from; a new object each time the user chooses Edit. */
  @Input() seed: { item: DependencyItem } | null = null;
  /** Emitted after the corrections were saved; the parent starts the re-run. */
  @Output() saved = new EventEmitter<void>();
  @Output() cancel = new EventEmitter<void>();

  readonly max = MAX_CORRECTIONS;
  rows = signal<EditorRow[]>([]);
  loading = signal(true);
  busy = signal(false);
  error = signal('');
  private loaded = false;
  private pendingSeed: { item: DependencyItem } | null = null;

  constructor(private api: ApiService) {}

  ngOnInit() {
    if (this.seed) this.pendingSeed = this.seed;
    this.api.dependencyOverrides(this.jobId).subscribe({
      next: list => {
        this.rows.set(list.map(fromOverride));
        this.loading.set(false); this.loaded = true;
        if (this.pendingSeed) { this.addSeed(this.pendingSeed); this.pendingSeed = null; }
      },
      error: e => { this.error.set(errorText(e)); this.loading.set(false); this.loaded = true; }
    });
  }

  ngOnChanges(c: SimpleChanges) {
    if (c['seed'] && !c['seed'].firstChange && this.seed) {
      if (this.loaded) this.addSeed(this.seed); else this.pendingSeed = this.seed;
    }
  }

  private addSeed(s: { item: DependencyItem }) {
    const fresh = rowFromItem(s.item);
    const same = (r: EditorRow) => r.artifactId === fresh.artifactId && r.groupId === fresh.groupId && r.replacesArtifactId === fresh.replacesArtifactId;
    if (!this.rows().some(same)) this.rows.update(rs => [...rs, fresh]);
  }

  add() { this.rows.update(rs => [...rs, { action: 'PIN', groupId: '', artifactId: '', version: '', replacesGroupId: '', replacesArtifactId: '' }]); }
  remove(i: number) { this.rows.update(rs => rs.filter((_, k) => k !== i)); }
  problem(r: EditorRow) { return rowProblem(r); }

  /** Rows are valid, and no two rows correct the same dependency. */
  valid(): boolean {
    const rs = this.rows();
    if (rs.some(r => rowProblem(r))) return false;
    const keys = rs.map(r => r.groupId.trim() + ':' + r.artifactId.trim());
    return new Set(keys).size === keys.length;
  }

  saveAndRerun() {
    if (!this.valid()) { this.error.set('Fix the highlighted fields, and correct each dependency only once.'); return; }
    this.busy.set(true); this.error.set('');
    this.api.saveDependencyOverrides(this.jobId, this.rows().map(toOverride)).subscribe({
      next: () => { this.busy.set(false); this.saved.emit(); },
      error: e => { this.error.set(errorText(e)); this.busy.set(false); }
    });
  }
}
