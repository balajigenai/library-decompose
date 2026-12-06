import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { forkJoin } from 'rxjs';
import { ApiService, JobStatus, errorText } from './api.service';
import { BadgeComponent } from './badge.component';

interface Cls { className: string; status: string; engine: string | null; }
interface Side { job: JobStatus; classes: Map<string, Cls>; counts: Partial<Record<string, number>>; engine: string; }

/** Compares two jobs (for example two versions of the same JAR) using their decompilation reports. */
@Component({
  selector: 'app-compare',
  standalone: true,
  imports: [BadgeComponent],
  template: `
    <h1>Compare jobs</h1>
    <p class="muted small">Pick two finished jobs, for example two versions of the same library. Uses the decompilation reports only.</p>
    @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
    <div class="bar">
      <label>Job A <select (change)="a.set($any($event.target).value)" aria-label="Job A"><option value="">Choose…</option>
        @for (j of jobs(); track j.jobId) { <option [value]="j.jobId">{{ j.jobId }} · {{ j.fileName }}</option> }</select></label>
      <label>Job B <select (change)="b.set($any($event.target).value)" aria-label="Job B"><option value="">Choose…</option>
        @for (j of jobs(); track j.jobId) { <option [value]="j.jobId">{{ j.jobId }} · {{ j.fileName }}</option> }</select></label>
      <button class="primary" (click)="run()" [disabled]="!a() || !b() || a() === b() || busy()">{{ busy() ? 'Comparing…' : 'Compare' }}</button>
    </div>
    @if (!jobs().length && loaded()) { <div class="card empty">No finished jobs to compare.</div> }
    @if (res(); as r) {
      <div class="cards">
        @for (s of [r.a, r.b]; track s.job.jobId) {
          <div class="card"><h3>{{ s.job.jobId }} <app-badge [value]="s.job.status" /></h3>
            <p class="muted small">{{ s.job.fileName }}</p>
            <dl><dt>Classes</dt><dd>{{ s.classes.size }}</dd><dt>Engine</dt><dd>{{ s.engine }}</dd>
              <dt>Success</dt><dd>{{ s.counts['SUCCESS'] ?? 0 }}</dd><dt>Partial</dt><dd>{{ s.counts['PARTIAL'] ?? 0 }}</dd>
              <dt>Failed / missing</dt><dd>{{ (s.counts['FAILED'] ?? 0) + (s.counts['MISSING'] ?? 0) }}</dd></dl></div>
        }
      </div>
      <div class="cards small3">
        <div class="card stat"><b class="diff-add">{{ r.onlyB.length }}</b><span>only in B</span></div>
        <div class="card stat"><b class="diff-del">{{ r.onlyA.length }}</b><span>only in A</span></div>
        <div class="card stat"><b>{{ r.changed.length }}</b><span>status or engine differs</span></div>
      </div>
      @if (r.changed.length) {
        <div class="card"><h3>Changed classes</h3>
          <table class="tbl"><thead><tr><th>Class</th><th>A</th><th>B</th></tr></thead><tbody>
            @for (c of r.changed.slice(0, 200); track c.name) { <tr><td class="mono">{{ c.name }}</td><td><app-badge [value]="c.a.status" /> {{ c.a.engine }}</td><td><app-badge [value]="c.b.status" /> {{ c.b.engine }}</td></tr> }
          </tbody></table>
          @if (r.changed.length > 200) { <p class="muted small">Showing 200 of {{ r.changed.length }}.</p> }
        </div>
      }
      @if (r.onlyA.length || r.onlyB.length) {
        <div class="cards">
          <div class="card"><h3>Only in A ({{ r.onlyA.length }})</h3><ul class="mono small">@for (n of r.onlyA.slice(0, 100); track n) { <li class="diff-del">{{ n }}</li> }</ul></div>
          <div class="card"><h3>Only in B ({{ r.onlyB.length }})</h3><ul class="mono small">@for (n of r.onlyB.slice(0, 100); track n) { <li class="diff-add">{{ n }}</li> }</ul></div>
        </div>
      }
      @if (!r.onlyA.length && !r.onlyB.length && !r.changed.length) { <div class="card empty">The two jobs have identical class sets and results.</div> }
    }
  `
})
export class CompareComponent implements OnInit {
  private api = inject(ApiService);
  jobs = signal<JobStatus[]>([]);
  loaded = signal(false);
  a = signal(''); b = signal('');
  busy = signal(false);
  error = signal('');
  res = signal<{ a: Side; b: Side; onlyA: string[]; onlyB: string[]; changed: { name: string; a: Cls; b: Cls }[] } | null>(null);
  ready = computed(() => !!this.a() && !!this.b());

  ngOnInit() {
    this.api.list(0, 100).subscribe({
      next: p => { this.jobs.set(p.items.filter(j => j.status === 'COMPLETED' || j.status === 'PARTIAL_SUCCESS')); this.loaded.set(true); },
      error: e => this.error.set(errorText(e))
    });
  }

  run() {
    this.busy.set(true); this.error.set(''); this.res.set(null);
    const ja = this.jobs().find(j => j.jobId === this.a())!, jb = this.jobs().find(j => j.jobId === this.b())!;
    forkJoin([this.api.report(ja.jobId, 'decompilation'), this.api.report(jb.jobId, 'decompilation')]).subscribe({
      next: ([ra, rb]) => {
        const A = this.side(ja, ra), B = this.side(jb, rb);
        const onlyA = [...A.classes.keys()].filter(k => !B.classes.has(k)).sort();
        const onlyB = [...B.classes.keys()].filter(k => !A.classes.has(k)).sort();
        const changed = [...A.classes.keys()].filter(k => B.classes.has(k)).map(k => ({ name: k, a: A.classes.get(k)!, b: B.classes.get(k)! }))
          .filter(x => x.a.status !== x.b.status || x.a.engine !== x.b.engine).sort((x, y) => x.name.localeCompare(y.name));
        this.res.set({ a: A, b: B, onlyA, onlyB, changed });
        this.busy.set(false);
      },
      error: e => { this.error.set(errorText(e)); this.busy.set(false); }
    });
  }

  private side(job: JobStatus, rep: any): Side {
    const classes = new Map<string, Cls>(), counts: Partial<Record<string, number>> = {};
    for (const r of rep?.results ?? []) {
      const name = String(r.hostClass).replace(/\//g, '.');
      classes.set(name, { className: name, status: r.status, engine: r.engine ?? null });
      counts[r.status] = (counts[r.status] ?? 0) + 1;
    }
    return { job, classes, counts, engine: rep?.primaryEngine ?? '-' };
  }
}
