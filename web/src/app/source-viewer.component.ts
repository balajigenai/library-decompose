import { Component, EventEmitter, Input, Output, computed, signal } from '@angular/core';
import { DiffLine, diffLines, withContext } from './diff';
import { BadgeComponent } from './badge.component';

export interface AlternateView { engine: string; status: string; issues: string[]; source: string; }

export interface CompileIssue { file: string; line: number; column: number; message: string; hint?: string; }

/** Shows one decompiled source file with the compiler errors from the validation report placed on their lines. */
@Component({
  selector: 'app-source-viewer',
  standalone: true,
  imports: [BadgeComponent],
  template: `
    <div class="card">
      <div class="row-actions">
        <h3 class="mono" style="margin:0">{{ path }}</h3>
        @if (engine) { <span class="muted small">decompiled by {{ engine }}</span> }
        <span class="small">@if (issues.length) { <b class="diff-del">{{ issues.length }} compile error(s)</b> } @else { no compile errors reported }</span>
        <button (click)="copy()">{{ copied() ? 'Copied' : 'Copy source' }}</button>
        @if (issues.length) { <button (click)="copyErrors()">Copy errors</button> }
        @if (engine) {
          <button (click)="compare.emit(otherEngine())" [disabled]="altLoading">{{ altLoading ? 'Decompiling…' : 'Compare with ' + otherEngine() }}</button>
        }
        <button (click)="closed.emit()">Close</button>
      </div>
      @if (hasHints()) { <p class="note small">Hints below describe typical decompiler artefacts; they are advice only and nothing was changed.</p> }
      @if (altError) { <p class="err" role="alert">{{ altError }}</p> }
      @if (alternate; as alt) {
        <div class="card">
          <div class="row-actions">
            <h3 style="margin:0">{{ engine }} (shipped) vs {{ alt.engine }}</h3>
            <app-badge [value]="alt.status" />
            <span class="small muted">{{ changed() }} changed line(s)</span>
            <button (click)="showSame.set(!showSame())">{{ showSame() ? 'Hide unchanged lines' : 'Show all lines' }}</button>
            <button (click)="copyAlt()">Copy {{ alt.engine }} source</button>
          </div>
          @if (alt.issues.length) { <p class="note small">{{ alt.issues.join('; ') }}</p> }
          @if (rows(); as rs) {
            <div class="code" role="region" aria-label="Differences between engines">
              @for (r of rs; track $index) {
                @if (r.kind === 'gap') { <div class="l gap"><span class="n">…</span><span class="muted">{{ r.text }} unchanged line(s)</span></div> }
                @else { <div class="l" [class.add]="r.kind === 'add'" [class.del]="r.kind === 'del'"><span class="n">{{ r.kind === 'add' ? '+' : r.kind === 'del' ? '-' : '' }}</span><span>{{ r.text }}</span></div> }
              }
            </div>
          } @else { <p class="muted">Too large for an inline comparison; use "Copy {{ alt.engine }} source".</p> }
        </div>
      }
      <div class="code" role="region" aria-label="Source code">
        @for (l of lines(); track $index) {
          <div class="l" [class.bad]="byLine().has($index + 1)" [id]="'L' + ($index + 1)"><span class="n">{{ $index + 1 }}</span><span>{{ l }}</span></div>
          @for (i of byLine().get($index + 1) ?? []; track i.message) {
            <div class="msg">{{ i.message }}@if (i.hint) { <div class="muted">Hint: {{ i.hint }}</div> }</div>
          }
        }
      </div>
    </div>
  `
})
export class SourceViewerComponent {
  @Input({ required: true }) path = '';
  @Input() engine: string | null = null;
  @Input() issues: CompileIssue[] = [];
  @Input() set source(v: string) { this.text.set(v); }
  @Input() alternate: AlternateView | null = null;
  @Input() altLoading = false;
  @Input() altError = '';
  @Output() closed = new EventEmitter<void>();
  @Output() compare = new EventEmitter<string>();
  showSame = signal(false);
  otherEngine() { return (this.engine ?? '').toUpperCase() === 'CFR' ? 'VINEFLOWER' : 'CFR'; }
  private diff = computed<DiffLine[] | null>(() => {
    const alt = this.alternate;
    return alt ? diffLines(this.text().replace(/\r\n/g, '\n').split('\n'), alt.source.replace(/\r\n/g, '\n').split('\n')) : null;
  });
  rows = computed(() => { const d = this.diff(); return d ? (this.showSame() ? d : withContext(d, 3)) : null; });
  changed = computed(() => (this.diff() ?? []).filter(l => l.kind !== 'same').length);
  copyAlt() { return this.toClipboard(this.alternate?.source ?? ''); }

  private text = signal('');
  copied = signal(false);
  hasHints() { return this.issues.some(i => !!i.hint); }
  lines = computed(() => this.text().replace(/\r\n/g, '\n').split('\n'));
  byLine = computed(() => {
    const m = new Map<number, CompileIssue[]>();
    for (const i of this.issues) m.set(i.line, [...(m.get(i.line) ?? []), i]);
    return m;
  });

  async copy() { await this.toClipboard(this.text()); this.copied.set(true); setTimeout(() => this.copied.set(false), 1500); }
  copyErrors() { return this.toClipboard(this.issues.map(i => `${i.file}:${i.line}:${i.column} ${i.message}`).join('\n')); }
  private async toClipboard(t: string) { try { await navigator.clipboard.writeText(t); } catch { /* clipboard blocked: user can still select the text */ } }
}
