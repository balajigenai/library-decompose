import { Component, Input, computed, signal } from '@angular/core';

interface Row { pkg: string; total: number; ok: number; partial: number; failed: number; compileErrors: number; }

/** Per-package fidelity: decompile status from decompilation.json and compile errors from validation.json. No extra API calls. */
@Component({
  selector: 'app-package-stats',
  standalone: true,
  template: `
    <div class="card">
      <h3>Fidelity by package</h3>
      <div class="legend"><span><b style="background:var(--ok)"></b>decompiled</span><span><b style="background:var(--warn)"></b>partial</span><span><b style="background:var(--bad)"></b>failed or missing</span></div>
      @if (rows().length) {
        <table class="tbl">
          <thead><tr><th>Package</th><th>Classes</th><th>Decompile status</th><th>Files with compile errors</th></tr></thead>
          <tbody>
            @for (r of shown(); track r.pkg) {
              <tr><td class="mono">{{ r.pkg || '(default)' }}</td><td>{{ r.total }}</td>
                <td><div class="seg" role="img" [attr.aria-label]="r.ok + ' decompiled, ' + r.partial + ' partial, ' + r.failed + ' failed'">
                  <i class="s-ok" [style.width.%]="100 * r.ok / r.total"></i><i class="s-warn" [style.width.%]="100 * r.partial / r.total"></i><i class="s-bad" [style.width.%]="100 * r.failed / r.total"></i></div></td>
                <td>{{ r.compileErrors || '-' }}</td></tr>
            }
          </tbody>
        </table>
        @if (rows().length > 12) { <button class="link" (click)="all.set(!all())">{{ all() ? 'Show fewer' : 'Show all ' + rows().length + ' packages' }}</button> }
      } @else { <p class="muted">No per-class results available.</p> }
    </div>
  `
})
export class PackageStatsComponent {
  @Input() set decompilation(v: any) { this.dec.set(v); }
  @Input() set validation(v: any) { this.val.set(v); }
  private dec = signal<any>(null);
  private val = signal<any>(null);
  all = signal(false);

  rows = computed<Row[]>(() => {
    const results: any[] = this.dec()?.results ?? [];
    const errFiles = new Set<string>((this.val()?.compilerErrors ?? []).map((e: any) => e.file));
    const m = new Map<string, Row>();
    for (const r of results) {
      const row = m.get(r.packageName) ?? { pkg: r.packageName, total: 0, ok: 0, partial: 0, failed: 0, compileErrors: 0 };
      row.total++;
      if (r.status === 'SUCCESS') row.ok++; else if (r.status === 'PARTIAL') row.partial++; else row.failed++;
      if (errFiles.has(r.sourcePath)) row.compileErrors++;
      m.set(r.packageName, row);
    }
    // worst packages first
    return [...m.values()].sort((a, b) => (b.failed + b.partial + b.compileErrors) - (a.failed + a.partial + a.compileErrors) || a.pkg.localeCompare(b.pkg));
  });
  shown = computed(() => this.all() ? this.rows() : this.rows().slice(0, 12));
}
