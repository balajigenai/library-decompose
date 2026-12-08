import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { KeyValuePipe, JsonPipe } from '@angular/common';
import { ActivatedRoute, ParamMap, Router, RouterLink } from '@angular/router';
import { Subscription, timer } from 'rxjs';
import { ApiService, AuditItem, ClassItem, DependencyItem, DependencyPage, JobStatus, PIPELINE, Page, PreviousRun, StageItem, TERMINAL, errorText } from './api.service';
import { BadgeComponent } from './badge.component';
import { DependencyEditorComponent } from './dependency-editor.component';
import { PagerComponent } from './pager.component';
import { CompileIssue, SourceViewerComponent } from './source-viewer.component';
import { PackageStatsComponent } from './package-stats.component';
import { RenameComponent } from './rename.component';
import { DEFAULT_PAGE_SIZE, lastValidPage, pageCount, pageParam, readPage, rememberSize, resolveSize, sizeParam } from './list-state';

type Tab = 'overview' | 'classes' | 'dependencies' | 'validation' | 'activity' | 'rename';
const TAB_IDS: Tab[] = ['overview', 'classes', 'dependencies', 'validation', 'activity', 'rename'];
const CLASS_STATUSES = ['SUCCESS', 'PARTIAL', 'FAILED', 'MISSING'];

@Component({
  selector: 'app-job-detail',
  standalone: true,
  imports: [RouterLink, BadgeComponent, PagerComponent, KeyValuePipe, JsonPipe, SourceViewerComponent, PackageStatsComponent, RenameComponent, DependencyEditorComponent],
  template: `
    <p><a routerLink="/jobs">&larr; Jobs</a></p>
    @if (job(); as j) {
      <div class="head">
        <div>
          <h1>{{ j.jobId }} <app-badge [value]="j.status" /></h1>
          <p class="muted">{{ j.fileName ?? analysis()?.originalFile }} · created {{ j.createdAt.slice(0, 16).replace('T', ' ') }}</p>
        </div>
        <div class="actions">
          @if (!done()) { <button (click)="cancel()" [disabled]="busy()">Cancel job</button> }
          @if (done()) {
            @if (confirmDelete()) { <button (click)="remove()" [disabled]="busy()">Confirm delete</button> <button (click)="confirmDelete.set(false)">Keep</button> }
            @else { <button (click)="confirmDelete.set(true)">Delete job</button> }
          }
          @if (done()) {
            <button type="button" (click)="downloadReport('html')" [disabled]="busy()">Report (HTML)</button>
            <button type="button" (click)="downloadReport('json')" [disabled]="busy()">Report (JSON)</button>
          }
          @if (j.status === 'COMPLETED' || j.status === 'PARTIAL_SUCCESS') {
            <fieldset class="dl-options">
              <legend class="small">Project download</legend>
              <label class="check"><input type="radio" name="dlreports" [checked]="includeReports()" (change)="includeReports.set(true)" /> Include reports (reports/ folder)</label>
              <label class="check"><input type="radio" name="dlreports" [checked]="!includeReports()" (change)="includeReports.set(false)" /> Exclude reports</label>
              @if (!includeReports()) { <p class="small muted">The README in the project still refers to the reports; the Report buttons give them separately.</p> }
            </fieldset>
            <button class="primary" (click)="download()" [disabled]="busy()">Download project (.zip)</button>
          }
        </div>
      </div>

      @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
      @if (j.errorMessage) { <p [class]="j.status === 'FAILED' ? 'err' : 'note'">{{ j.errorMessage }}</p> }

      <ol class="steps" aria-label="Pipeline stages">
        @for (s of stages; track s; let i = $index) {
          <li [class.done]="stageIndex() > i || (done() && j.status !== 'FAILED' && j.status !== 'CANCELLED')"
              [class.now]="stageIndex() === i && !done()">{{ s.replace('_', ' ').toLowerCase() }}</li>
        }
      </ol>
      <progress [value]="j.progress" max="100" class="wide" [attr.aria-label]="'Progress ' + j.progress + '%'"></progress>
      <p class="muted small">{{ j.progress }}% · {{ j.processedClasses }} / {{ j.totalClasses }} classes
        @if (j.decompilerEngine) { · engine {{ j.decompilerEngine }} }</p>

      @if (done()) {
        <div class="tabs" role="tablist">
          @for (t of tabs; track t.id) {
            <button role="tab" [attr.aria-selected]="tab() === t.id" [class.on]="tab() === t.id" (click)="open(t.id)">{{ t.label }}</button>
          }
        </div>

        @switch (tab()) {
          @case ('overview') {
            <div class="cards">
              <div class="card"><h3>Archive</h3>
                <dl>
                  <dt>Type</dt><dd>{{ analysis()?.jarType ?? '-' }}</dd>
                  <dt>Java target</dt><dd>{{ analysis()?.javaRelease ?? '-' }}</dd>
                  <dt>Classes</dt><dd>{{ analysis()?.classCount ?? '-' }}</dd>
                  <dt>Nested JARs</dt><dd>{{ analysis()?.nestedJars?.length ?? 0 }}</dd>
                  <dt>Main class</dt><dd>{{ analysis()?.mainClass ?? '-' }}</dd>
                  <dt>Signed</dt><dd>{{ analysis()?.signed ? 'yes (signatures not reproduced)' : 'no' }}</dd>
                </dl>
              </div>
              <div class="card"><h3>Decompilation</h3>
                @if (decomp(); as d) {
                  <dl>
                    <dt>Engine</dt><dd>{{ d.primaryEngine }}@if (d.fallbackEngine) { + {{ d.fallbackEngine }} fallback }</dd>
                    <dt>Success</dt><dd>{{ d.success }}</dd>
                    <dt>Partial</dt><dd>{{ d.partial }}</dd>
                    <dt>Failed</dt><dd>{{ d.failed }}</dd>
                    <dt>Missing</dt><dd>{{ d.missing }}</dd>
                    <dt>Fallback helped</dt><dd>{{ d.fallbackImproved }} of {{ d.fallbackAttempted }}</dd>
                  </dl>
                } @else { <p class="muted">Not available.</p> }
              </div>
              <div class="card"><h3>Build</h3>
                @if (validation(); as v) {
                  <p><app-badge [value]="v.buildStatus" /></p>
                  @if (v.interpretation) { <p class="small">{{ v.interpretation }}</p> }
                  @if (v.equivalence?.summary) { <p class="small">Similarity to the original bytecode: <b>{{ pct(v.equivalence.summary.averageScore) }}</b></p> }
                } @else { <p class="muted">Not available.</p> }
              </div>
            </div>
            <app-package-stats [decompilation]="decomp()" [validation]="validation()" />
            @if (analysis()?.warnings?.length) {
              <div class="card"><h3>Warnings</h3><ul>@for (w of analysis().warnings; track $index) { <li>{{ w }}</li> }</ul></div>
            }
            <details><summary>Raw analysis report</summary><pre>{{ analysis() | json }}</pre></details>
          }

          @case ('classes') {
            <div class="bar">
              <label>Show
                <select (change)="setClassFilter($any($event.target).value)">
                  <option value="" [selected]="!filter()">All</option>
                  @for (s of classStatuses; track s) { <option [selected]="filter() === s">{{ s }}</option> }
                </select>
              </label>
              <input placeholder="Filter by class name" [value]="q()" (input)="setClassQuery($any($event.target).value)" aria-label="Filter classes" />
            </div>
            @if (viewerError()) { <p class="err" role="alert">{{ viewerError() }}</p> }
            @if (viewing(); as v) {
              <app-source-viewer [path]="v.path" [engine]="v.engine" [issues]="v.issues" [source]="v.text" [alternate]="alt()" [altLoading]="altLoading()" [altError]="altError()"
                (compare)="compareWith($event)" (closed)="closeViewer()" />
            } @else if (loadingSource()) { <p class="muted">Loading source from the result archive…</p> }
            @if (classes(); as p) {
              <table class="tbl">
                <thead><tr><th>Class</th><th>Decompiled</th><th>Engine</th><th>Compiled</th><th>Class version</th><th></th></tr></thead>
                <tbody>
                  @for (c of classes()!.items; track c.className) {
                    <tr><td class="mono">{{ c.className }}</td><td><app-badge [value]="c.decompilationStatus" /></td>
                      <td>{{ c.selectedEngine ?? '-' }}</td><td><app-badge [value]="c.compilationStatus" /></td><td>{{ c.classVersion }}</td>
                      <td>@if (c.generatedSourcePath && canView()) { <button class="link" (click)="view(c)">View source</button> }</td></tr>
                  } @empty { <tr><td colspan="6" class="muted">No classes match.</td></tr> }
                </tbody>
              </table>
              <app-pager [page]="p.page" [size]="p.size" [total]="p.totalElements" [totalPages]="p.totalPages"
                (pageChange)="goClassPage($event)" (sizeChange)="changeClassPageSize($event)" />
            } @else { <p class="muted">Loading…</p> }
          }

          @case ('dependencies') {
            @if (deps(); as d) {
              <div class="cards small3">
                <div class="card stat"><b>{{ d.identifiedDependencies }}</b><span>identified</span></div>
                <div class="card stat"><b>{{ d.resolvedDependencies }}</b><span>resolved</span></div>
                <div class="card stat"><b>{{ d.unresolvedDependencies }}</b><span>need attention</span></div>
              </div>
              @if (canRerun()) {
                @if (editing()) {
                  <app-dependency-editor [jobId]="id" [seed]="editorSeed()" (saved)="saveCorrections()" (cancel)="closeEditor()" />
                } @else {
                  <div class="row-actions"><button type="button" (click)="openEditor()">Edit dependencies</button>
                    <span class="small muted">Correct, add or leave out dependencies, then re-run.</span></div>
                }
              }
              <table class="tbl">
                <thead><tr><th>Dependency</th><th>Version</th><th>Type</th><th>Confidence</th><th>Resolution</th><th>Evidence</th>@if (canRerun()) { <th><span class="sr-only">Actions</span></th> }</tr></thead>
                <tbody>
                  @for (x of d.dependencies; track $index) {
                    <tr><td class="mono">{{ x.groupId ?? '?' }}:{{ x.artifactId ?? '?' }}</td><td>{{ x.version ?? '-' }}</td><td>{{ x.dependencyType }}</td>
                      <td><app-badge [value]="x.confidenceLevel" /></td><td><app-badge [value]="x.resolutionStatus" /></td>
                      <td class="small" [title]="x.identificationMethod">{{ x.evidence }}</td>
                      @if (canRerun()) { <td>@if (x.dependencyType !== 'JDK') { <button type="button" class="link" (click)="editDependency(x)"
                        [attr.aria-label]="'Edit ' + (x.groupId ?? '?') + ':' + (x.artifactId ?? '?')">Edit</button> }</td> }
                    </tr>
                  }
                </tbody>
              </table>
              <app-pager [page]="d.page" [size]="depPageSize()" [total]="d.totalElements" [totalPages]="depPages(d)"
                (pageChange)="goDepPage($event)" (sizeChange)="changeDepPageSize($event)" />
              <p class="muted small">CONFIRMED = embedded Maven metadata or bundled JAR · HIGH = known mapping or file name · PROBABLE = partial evidence · UNRESOLVED = no artifact identified.</p>
            } @else { <p class="muted">Loading…</p> }
          }

          @case ('validation') {
            @if (canRerun()) {
              <div class="card rerun">
                <p>This job ended <b>{{ job()!.status }}</b>. Re-run it from the stored JAR with repair switched on (no new upload; analysis and decompilation run again).</p>
                <button type="button" (click)="rerun()" [disabled]="busy()">Re-run with repair</button>
              </div>
            }
            @if (previousRun(); as pr) {
              <div class="card" aria-live="polite"><h3>Compared with the previous run</h3>
                <p>Previous: <b>{{ pr.status }}</b>, build <b>{{ pr.buildStatus ?? 'unknown' }}</b>, {{ pr.compilerErrors ?? 'unknown' }} compiler errors.
                  @if (validation(); as nv) { Now: <b>{{ job()?.status }}</b>, build <b>{{ nv.buildStatus }}</b>, {{ nv.compilerErrors?.length ?? 0 }} compiler errors. }
                  @else { The new run is not finished yet. }</p>
              </div>
            }
            @if (validation(); as v) {
              <div class="card"><h3>Build result <app-badge [value]="v.buildStatus" /></h3>
                @if (v.shippedPom) { <p>Shipped pom: <b>{{ v.shippedPom.result }}</b> ({{ v.shippedPom.errorCount }} compiler errors)</p> }
                @if (v.validationPom) { <p>Validation pom (bundled JARs): <b>{{ v.validationPom.result }}</b></p> }
                @if (v.interpretation) { <p>{{ v.interpretation }}</p> }
              </div>
              @if (equivalence(); as eq) {
                <div class="card"><h3>Similarity to the original bytecode</h3>
                  @if (eq.available) {
                    <p class="small muted">{{ eq.disclaimer }}</p>
                    <div class="cards small3">
                      <div class="card stat"><b>{{ pct(eq.summary.averageScore) }}</b><span>average score</span></div>
                      <div class="card stat"><b>{{ eq.summary.identical }} / {{ eq.summary.originalClasses }}</b><span>identical</span></div>
                      <div class="card stat"><b>{{ eq.summary.medium + eq.summary.low }}</b><span>medium or low</span></div>
                    </div>
                    <p class="small">High (90%+): {{ eq.summary.high }} · Medium (70-90%): {{ eq.summary.medium }} · Low or missing: {{ eq.summary.low }}
                      @if (eq.summary.extra) { · Extra classes after recompiling: {{ eq.summary.extra }} }</p>
                    <table class="tbl"><thead><tr><th>Class</th><th>Score</th><th>Structure</th><th>Behaviour</th><th>Differences</th></tr></thead>
                      <tbody>
                        @for (c of eqRows(eq); track c.className) {
                          <tr><td class="mono">{{ c.className }}</td><td><app-badge [value]="c.status === 'HIGH' ? 'SIMILAR' : c.status" /> {{ pct(c.score) }}</td><td>{{ pct(c.structure) }}</td><td>{{ pct(c.behaviour) }}</td>
                            <td class="small">
                              @for (m of c.missingMembers; track m) { <div class="diff-del">missing {{ m }}</div> }
                              @for (m of c.extraMembers; track m) { <div class="diff-add">extra {{ m }}</div> }
                              @for (m of c.weakMethods; track m.method) { <div>{{ m.method }} · {{ pct(m.score) }}</div> }
                            </td></tr>
                        }
                      </tbody></table>
                    @if (eq.classes.length > 15) { <button class="link" (click)="showAllEq.set(!showAllEq())">{{ showAllEq() ? 'Show fewer' : 'Show all ' + eq.classes.length + ' classes' }}</button> }
                  } @else { <p class="muted">{{ eq.reason }}</p> }
                </div>
              }
              @if (v.repairs?.attempted) {
                <div class="card"><h3>Automatic repair ({{ v.repairs.accepted }} of {{ v.repairs.attempted }} classes fixed)</h3>
                  <p class="small">Classes with compile errors were decompiled again with the other engine. A replacement is kept only if it has fewer errors and nothing else got worse.</p>
                  <table class="tbl"><thead><tr><th>Class</th><th>Engine</th><th>Result</th></tr></thead>
                    <tbody>@for (c of v.repairs.classes; track c.class) { <tr><td class="mono">{{ c.class }}</td><td>{{ c.from }} → {{ c.to }}</td><td class="small"><app-badge [value]="c.accepted ? 'ACCEPTED' : 'KEPT_ORIGINAL'" /> {{ c.reason }}</td></tr> }</tbody></table>
                </div>
              }
              @if (v.fixes?.attempted) {
                <div class="card"><h3>Source fixes ({{ v.fixes.accepted }} of {{ v.fixes.attempted }} files fixed)</h3>
                  <p class="small">Small typed rewrites (for example <span class="mono">List.of()</span> to <span class="mono">List.&lt;Foo&gt;of()</span>, or a cast to the declared type) were tried on files with decompiler-type errors. A rewrite is kept only if the rebuilt project has fewer errors and nothing else got worse.</p>
                  <table class="tbl"><thead><tr><th>File</th><th>Change</th><th>Result</th></tr></thead>
                    <tbody>@for (f of v.fixes.files; track f.file) { <tr><td class="mono">{{ f.file }}</td>
                      <td class="small">@for (ch of f.changes; track ch.line) { <div><span class="mono">L{{ ch.line }}</span> {{ ch.rule }}<br><span class="mono">{{ ch.before }}</span><br>→ <span class="mono">{{ ch.after }}</span></div> }</td>
                      <td class="small"><app-badge [value]="f.accepted ? 'ACCEPTED' : 'KEPT_ORIGINAL'" /> {{ f.reason }}</td></tr> }</tbody></table>
                </div>
              }
              @if (v.missingPackages && (v.missingPackages | keyvalue).length) {
                <div class="card"><h3>Missing packages</h3>
                  <table class="tbl"><thead><tr><th>Package</th><th>Suggested artifact</th></tr></thead>
                    <tbody>@for (m of v.missingPackages | keyvalue; track m.key) { <tr><td class="mono">{{ m.key }}</td><td>{{ m.value }}</td></tr> }</tbody></table>
                </div>
              }
              @if (v.dependencyResolutionErrors?.length) {
                <div class="card"><h3>Dependency resolution errors</h3><ul>@for (e of v.dependencyResolutionErrors; track $index) { <li class="small mono">{{ e }}</li> }</ul></div>
              }
              @if (v.compilerErrors?.length) {
                <div class="card"><div class="row-actions"><h3 style="margin:0">Compiler errors ({{ v.compilerErrors.length }})</h3><button (click)="copyErrors(v.compilerErrors)">{{ copiedErrors() ? 'Copied' : 'Copy all' }}</button></div>
                  <table class="tbl"><thead><tr><th>File</th><th>Line</th><th>Message</th></tr></thead>
                    <tbody>@for (e of v.compilerErrors; track $index) { <tr><td class="mono">{{ e.file }}</td><td>{{ e.line }}:{{ e.column }}</td><td class="small">{{ e.message }}@if (e.hint) { <div class="muted">Hint: {{ e.hint }}</div> }</td></tr> }</tbody></table>
                </div>
              }
              @if (v.buildStatus === 'SKIPPED' || v.buildStatus === 'SKIPPED_NO_SOURCES') { <p class="note">Compilation was not verified for this job.</p> }
            } @else { <p class="muted">No validation report.</p> }
          }

          @case ('rename') { <app-rename [jobId]="id" /> }

          @case ('activity') {
            <div class="card"><h3>Stage timings</h3>
              @if (stageHistory(); as st) {
                @if (st.length) {
                  <table class="tbl"><thead><tr><th>Stage</th><th>Status</th><th>Duration</th><th>Attempt</th><th>Error</th></tr></thead>
                    <tbody>@for (x of st; track $index) { <tr><td>{{ x.stage.replace('_', ' ').toLowerCase() }}</td><td><app-badge [value]="x.status" /></td>
                      <td>{{ duration(x.durationMs) }}</td><td>{{ x.attempt }}</td><td class="small">{{ x.error ?? '' }}</td></tr> }</tbody></table>
                } @else { <p class="muted">No stage records.</p> }
              } @else { <p class="muted">Loading…</p> }
            </div>
            <div class="card"><h3>Audit trail</h3>
              @if (auditItems(); as a) {
                @if (a.length) {
                  <table class="tbl"><thead><tr><th>When</th><th>Event</th><th>Detail</th></tr></thead>
                    <tbody>@for (x of a; track $index) { <tr><td>{{ x.at.slice(0, 19).replace('T', ' ') }}</td><td>{{ x.event }}</td><td class="small mono">{{ x.detail ?? '' }}</td></tr> }</tbody></table>
                } @else { <p class="muted">No audit events.</p> }
              } @else { <p class="muted">Loading…</p> }
            </div>
          }
        }
      }
    } @else if (missing()) {
      <div class="card empty">Job not found for this user.</div>
    } @else { <p class="muted">Loading…</p> }
  `
})
export class JobDetailComponent implements OnInit, OnDestroy {
  private api = inject(ApiService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  readonly stages = PIPELINE.slice(1);
  readonly classStatuses = CLASS_STATUSES;
  readonly tabs: { id: Tab; label: string }[] = [
    { id: 'overview', label: 'Overview' }, { id: 'classes', label: 'Classes' },
    { id: 'dependencies', label: 'Dependencies' }, { id: 'validation', label: 'Validation' }, { id: 'activity', label: 'Activity' }, { id: 'rename', label: 'Rename' }];

  id = '';
  job = signal<JobStatus | null>(null);
  missing = signal(false);
  error = signal('');
  busy = signal(false);
  tab = signal<Tab>('overview');
  analysis = signal<any>(null);
  decomp = signal<any>(null);
  validation = signal<any>(null);
  equivalence = signal<any>(null);
  showAllEq = signal(false);
  classes = signal<Page<ClassItem> | null>(null);
  classPageSize = signal(20);
  depPageSize = signal(DEFAULT_PAGE_SIZE);
  private classPage = 0;
  private depPage = 0;
  deps = signal<DependencyPage | null>(null);
  filter = signal('');
  q = signal('');
  viewing = signal<{ path: string; engine: string | null; text: string; issues: CompileIssue[] } | null>(null);
  viewerError = signal('');
  alt = signal<{ engine: string; status: string; issues: string[]; source: string } | null>(null);
  altLoading = signal(false);
  altError = signal('');
  loadingSource = signal(false);
  copiedErrors = signal(false);
  stageHistory = signal<StageItem[] | null>(null);
  auditItems = signal<AuditItem[] | null>(null);
  confirmDelete = signal(false);
  includeReports = signal(true);     // project download: keep the reports/ folder (default) or leave it out
  previousRun = signal<PreviousRun | null>(null);
  editing = signal(false);
  editorSeed = signal<{ item: DependencyItem } | null>(null);
  private sub?: Subscription;
  private classRequest?: Subscription;
  private depRequest?: Subscription;
  private urlSub?: Subscription;
  private queryDebounce?: ReturnType<typeof setTimeout>;
  private classKey = '';
  private classQuery = '';
  private depKey = '';
  private lastTab: Tab | null = null;
  private reportsLoaded = false;

  canRerun = computed(() => this.done() && (this.job()?.status === 'PARTIAL_SUCCESS' || this.job()?.status === 'FAILED'));
  done = computed(() => !!this.job() && TERMINAL.includes(this.job()!.status));
  stageIndex = computed(() => this.stages.indexOf(this.job()?.currentStage ?? ''));

  ngOnInit() {
    this.id = this.route.snapshot.paramMap.get('id') ?? '';
    this.sub = timer(0, 2000).subscribe(() => this.poll());
    this.urlSub = this.route.queryParamMap.subscribe(p => this.applyUrl(p));
  }
  ngOnDestroy() {
    this.sub?.unsubscribe();
    this.urlSub?.unsubscribe();
    this.classRequest?.unsubscribe();
    this.depRequest?.unsubscribe();
    clearTimeout(this.queryDebounce);
  }

  /** The address holds the tab and each list's own state: tab, cpage/csize/cstatus/cq (Classes), dpage/dsize (Dependencies). */
  private applyUrl(p: ParamMap) {
    const t = p.get('tab') as Tab | null;
    const tab: Tab = t && TAB_IDS.includes(t) ? t : 'overview';
    this.tab.set(tab);
    const status = p.get('cstatus');
    this.filter.set(status && CLASS_STATUSES.includes(status) ? status : '');
    if (this.queryDebounce === undefined) this.q.set(p.get('cq') ?? '');   // do not overwrite text still being typed
    this.classQuery = (p.get('cq') ?? '').trim();
    this.classPage = readPage(p.get('cpage')); this.classPageSize.set(resolveSize(p.get('csize'), 'classes'));
    this.depPage = readPage(p.get('dpage')); this.depPageSize.set(resolveSize(p.get('dsize'), 'deps'));

    const classKey = `${this.classPage}:${this.classPageSize()}:${this.filter()}:${this.classQuery}`;
    if (tab === 'classes' && (!this.classes() || classKey !== this.classKey)) { this.classKey = classKey; this.fetchClasses(); }
    const depKey = `${this.depPage}:${this.depPageSize()}`;
    if (tab === 'dependencies' && (!this.deps() || depKey !== this.depKey)) { this.depKey = depKey; this.fetchDeps(); }
    if (tab === 'activity' && this.lastTab !== 'activity') this.loadActivity();
    this.lastTab = tab;
  }
  private nav(changes: Record<string, string | null>, replace = false) {
    this.router.navigate([], { relativeTo: this.route, queryParams: changes, queryParamsHandling: 'merge', replaceUrl: replace });
  }

  private poll() {
    if (this.done() && this.reportsLoaded) { this.sub?.unsubscribe(); return; }
    this.api.status(this.id).subscribe({
      next: j => {
        this.job.set(j);
        if (TERMINAL.includes(j.status) && !this.reportsLoaded) { this.reportsLoaded = true; this.loadReports(); }
      },
      error: e => { if ((e as any).status === 404) { this.missing.set(true); this.sub?.unsubscribe(); } else this.error.set(errorText(e)); }
    });
  }

  private loadReports() {
    this.api.report(this.id, 'analysis').subscribe({ next: r => this.analysis.set(r), error: () => {} });
    this.api.report(this.id, 'decompilation').subscribe({ next: r => this.decomp.set(r), error: () => {} });
    this.api.report(this.id, 'validation').subscribe({ next: r => this.validation.set(r), error: () => {} });
    this.api.report(this.id, 'equivalence').subscribe({ next: r => this.equivalence.set(r), error: () => {} });
    this.api.previousRun(this.id).subscribe({ next: r => this.previousRun.set(r), error: () => this.previousRun.set(null) });
  }

  open(t: Tab) { this.nav({ tab: t === 'overview' ? null : t }); }

  private fetchClasses() {
    this.classRequest?.unsubscribe();   // latest wins
    this.classRequest = this.api.classes(this.id, this.classPage, this.classPageSize(), this.filter(), this.classQuery).subscribe({
      next: r => {
        const last = lastValidPage(r.totalElements, this.classPageSize());
        if (this.classPage > last) { this.nav({ cpage: pageParam(last) }, true); return; }   // stale page: fix the address, no history entry
        this.classes.set(r);
      },
      error: e => this.error.set(errorText(e))
    });
  }
  goClassPage(p: number) { this.nav({ cpage: pageParam(Math.max(p, 0)) }); }
  changeClassPageSize(size: number) { rememberSize('classes', size); this.nav({ csize: sizeParam(size), cpage: null }); }
  setClassFilter(value: string) { this.nav({ cstatus: value || null, cpage: null }); }
  setClassQuery(value: string) {
    this.q.set(value); clearTimeout(this.queryDebounce);
    this.queryDebounce = setTimeout(() => { this.queryDebounce = undefined; this.nav({ cq: value || null, cpage: null }, true); }, 300);
  }

  private fetchDeps() {
    this.depRequest?.unsubscribe();   // latest wins
    this.depRequest = this.api.dependencies(this.id, this.depPage, this.depPageSize()).subscribe({
      next: r => {
        const last = lastValidPage(r.totalElements, this.depPageSize());
        if (this.depPage > last) { this.nav({ dpage: pageParam(last) }, true); return; }
        this.deps.set(r);
      },
      error: e => this.error.set(errorText(e))
    });
  }
  depPages(d: DependencyPage) { return pageCount(d.totalElements, this.depPageSize()); }
  goDepPage(p: number) { this.nav({ dpage: pageParam(Math.max(p, 0)) }); }
  changeDepPageSize(size: number) { rememberSize('deps', size); this.nav({ dsize: sizeParam(size), dpage: null }); }

  canView = computed(() => this.job()?.status === 'COMPLETED' || this.job()?.status === 'PARTIAL_SUCCESS');

  /** Fetches one decompiled source file from the API (the server reads it out of the result archive). */
  view(c: ClassItem) {
    const path = c.generatedSourcePath!;
    this.viewerError.set(''); this.loadingSource.set(true); this.viewing.set(null); this.alt.set(null); this.altError.set('');
    this.api.source(this.id, path).subscribe({
      next: text => {
        const issues: CompileIssue[] = (this.validation()?.compilerErrors ?? []).filter((e: any) => e.file === path);
        this.viewing.set({ path, engine: c.selectedEngine, text, issues });
        this.loadingSource.set(false);
      },
      error: e => { this.viewerError.set('Could not open the source: ' + errorText(e)); this.loadingSource.set(false); }
    });
  }

  compareWith(engine: string) {
    const v = this.viewing();
    if (!v) return;
    this.altLoading.set(true); this.altError.set('');
    this.api.alternate(this.id, v.path, engine).subscribe({
      next: a => { this.alt.set(a); this.altLoading.set(false); },
      error: e => { this.altError.set(errorText(e)); this.altLoading.set(false); }
    });
  }

  closeViewer() { this.viewing.set(null); this.alt.set(null); this.altError.set(''); }

  loadActivity() {
    this.api.stages(this.id).subscribe({ next: r => this.stageHistory.set(r), error: e => this.error.set(errorText(e)) });
    this.api.audit(this.id).subscribe({ next: r => this.auditItems.set(r.items), error: () => this.auditItems.set([]) });
  }

  openEditor() { this.editorSeed.set(null); this.editing.set(true); }
  editDependency(x: DependencyItem) { this.editorSeed.set({ item: x }); this.editing.set(true); }
  closeEditor() { this.editing.set(false); this.editorSeed.set(null); }
  /** The editor saved the corrections: start the re-run, which uses them. */
  saveCorrections() { this.rerun(); }

  /** Starts a re-run; on success the old results are cleared and polling resumes until the job finishes again. Errors keep the old results. */
  rerun() {
    this.busy.set(true); this.error.set('');
    this.api.rerun(this.id).subscribe({
      next: r => {
        this.busy.set(false);
        this.closeEditor();
        this.reportsLoaded = false;
        for (const s of [this.analysis, this.decomp, this.validation, this.equivalence, this.classes, this.deps, this.previousRun] as { set(v: any): void }[]) s.set(null);
        this.classKey = ''; this.depKey = '';
        this.job.update(j => j && { ...j, status: r.status, progress: 0, errorMessage: null, completedAt: null });
        this.sub?.unsubscribe();
        this.sub = timer(0, 2000).subscribe(() => this.poll());
      },
      error: e => { this.error.set(errorText(e)); this.busy.set(false); }
    });
  }

  pct(x: number) { return Math.round(x * 1000) / 10 + '%'; }
  eqRows(eq: any): any[] { return this.showAllEq() ? eq.classes : eq.classes.filter((c: any) => c.status !== 'IDENTICAL').slice(0, 15); }

  duration(ms: number | null) { return ms == null ? '-' : ms < 1000 ? ms + ' ms' : (ms / 1000).toFixed(1) + ' s'; }

  remove() {
    this.busy.set(true);
    this.api.remove(this.id).subscribe({ next: () => this.router.navigate(['/jobs']), error: e => { this.error.set(errorText(e)); this.busy.set(false); this.confirmDelete.set(false); } });
  }

  async copyErrors(errs: CompileIssue[]) {
    try { await navigator.clipboard.writeText(errs.map(e => `${e.file}:${e.line}:${e.column} ${e.message}`).join('\n')); } catch { return; }
    this.copiedErrors.set(true); setTimeout(() => this.copiedErrors.set(false), 1500);
  }

  cancel() {
    this.busy.set(true);
    this.api.cancel(this.id).subscribe({ next: () => { this.busy.set(false); this.poll(); }, error: e => { this.error.set(errorText(e)); this.busy.set(false); } });
  }

  /** Saves the one-file job report. Errors come back as a JSON blob, so the message is read out of it. */
  downloadReport(format: 'html' | 'json') {
    this.busy.set(true);
    this.error.set('');
    this.api.jobReport(this.id, format).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url; a.download = `${this.id}-report.${format}`; a.click();
        URL.revokeObjectURL(url);
        this.busy.set(false);
      },
      error: async e => {
        let msg = errorText(e);
        try { const t = await (e.error as Blob).text(); const j = JSON.parse(t); msg = `${j.message} (${j.code})`; } catch { /* keep fallback */ }
        this.error.set(msg); this.busy.set(false);
      }
    });
  }

  download() {
    this.busy.set(true);
    this.error.set('');
    const reports = this.includeReports();
    this.api.download(this.id, reports).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url; a.download = `${this.id}-reconstructed${reports ? '' : '-no-reports'}.zip`; a.click();
        URL.revokeObjectURL(url);
        this.busy.set(false);
      },
      error: async e => {
        // blob error bodies are JSON text: read the message out
        let msg = errorText(e);
        try { const t = await (e.error as Blob).text(); const j = JSON.parse(t); msg = `${j.message} (${j.code})`; } catch { /* keep fallback */ }
        this.error.set(msg); this.busy.set(false);
      }
    });
  }
}
