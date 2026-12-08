import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService, UploadOptions, errorText } from './api.service';

@Component({
  selector: 'app-upload',
  standalone: true,
  imports: [FormsModule],
  template: `
    <h1>New reconstruction job</h1>
    <p class="muted">Upload a JAR to decompile into a Maven project. The JAR is analysed and decompiled, never executed.</p>

    <form (ngSubmit)="submit()" class="card">
      <div class="drop" [class.over]="over()" (dragover)="$event.preventDefault(); over.set(true)" (dragleave)="over.set(false)"
           (drop)="$event.preventDefault(); over.set(false); pick($event.dataTransfer?.files?.[0])">
        <input id="f" type="file" accept=".jar,application/java-archive" (change)="pick($any($event.target).files?.[0])" />
        <label for="f">{{ file() ? file()!.name + ' (' + size(file()!.size) + ')' : 'Choose a .jar file or drop it here' }}</label>
      </div>

      <fieldset>
        <legend>Entitlement</legend>
        <p class="muted small">Required when the platform enforces attestation: confirm you are entitled to reconstruct this JAR.</p>
        <div class="grid2">
          <label>Licence basis
            <select name="basis" [(ngModel)]="o.licenseBasis">
              <option value="">Select…</option>
              <option value="OWNED">Owned by us</option>
              <option value="VENDOR_AGREEMENT">Vendor agreement permits it</option>
              <option value="OPEN_SOURCE">Open-source licence</option>
            </select>
          </label>
          <label>Approval reference
            <input name="ref" [(ngModel)]="o.approvalReference" placeholder="Ticket or agreement id" />
          </label>
        </div>
      </fieldset>

      <fieldset>
        <legend>Options</legend>
        <div class="grid2">
          <label>Decompiler
            <select name="strat" [(ngModel)]="o.decompilerStrategy">
              <option value="AUTO">Auto (Vineflower, CFR fallback)</option>
              <option value="VINEFLOWER">Vineflower</option>
              <option value="CFR">CFR</option>
            </select>
          </label>
          <label>Build tool
            <select name="bt" [(ngModel)]="o.buildTool"><option value="MAVEN">Maven</option></select>
          </label>
        </div>
        <label class="check"><input type="checkbox" name="val" [(ngModel)]="o.validationEnabled" /> Compile the result in an isolated Maven build</label>
        <label class="check"><input type="checkbox" name="fb" [(ngModel)]="o.fallbackEnabled" /> Retry failed classes with the second decompiler</label>
        <label class="check"><input type="checkbox" name="nest" [(ngModel)]="o.includeNestedJars" /> Include nested JARs (Spring Boot fat JARs)</label>
        <label class="check"><input type="checkbox" name="rep" [(ngModel)]="o.repair" /> Repair classes that do not compile (re-decompile with the other engine, keep only if better)</label>
        @if (o.repair) {
          <label>Max classes to repair <span class="muted small">(0 = server default; the server cap still applies)</span>
            <input type="number" name="maxrep" min="0" max="500" [(ngModel)]="o.maxRepairClasses" />
          </label>
        }
      </fieldset>

      <fieldset>
        <legend>Parent pom (optional)</legend>
        <label for="pp">Parent or BOM pom files (.xml / .pom) <span class="muted small">help fill in dependency versions that the JAR's own pom inherits from a parent</span></label>
        <input id="pp" type="file" multiple accept=".xml,.pom,application/xml,text/xml" (change)="pickPoms($any($event.target).files)" />
        @if (poms().length) { <p class="small">{{ poms().length }} pom file(s) will be used: {{ pomNames() }}. Add the parent first and any BOM it imports.</p> }
      </fieldset>

      <fieldset>
        <legend>Rename (optional)</legend>
        <label for="rm">Rename mapping file (.json) <span class="muted small">applied automatically when the job has finished; the original result is kept</span></label>
        <input id="rm" type="file" accept=".json,application/json" (change)="pickMapping($any($event.target).files?.[0])" />
        @if (mapping(); as m) { <p class="small">{{ m.name }} will be applied after the job. Format: <span class="mono">{{ '{' }}"packages":[{{ '{' }}"from","to"{{ '}' }}],"classes":[{{ '{' }}"from","to"{{ '}' }}]{{ '}' }}</span>. You can also save one from the Rename tab.</p> }
      </fieldset>

      @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
      <button class="primary" type="submit" [disabled]="busy() || !file()">{{ busy() ? 'Uploading…' : 'Start reconstruction' }}</button>
    </form>
  `
})
export class UploadComponent {
  private api = inject(ApiService);
  private router = inject(Router);
  file = signal<File | null>(null);
  over = signal(false);
  busy = signal(false);
  error = signal('');
  mapping = signal<File | null>(null);
  poms = signal<File[]>([]);
  // one key per form session: a double click or retry after a timeout returns the same job
  private key = crypto.randomUUID();
  o: UploadOptions = { decompilerStrategy: 'AUTO', buildTool: 'MAVEN', validationEnabled: true, fallbackEnabled: true,
    includeNestedJars: true, repair: true, maxRepairClasses: 0, licenseBasis: '', approvalReference: '' };

  pick(f?: File | null) {
    this.error.set('');
    if (!f) return;
    if (!f.name.toLowerCase().endsWith('.jar')) { this.error.set('Only .jar files are accepted.'); return; }
    this.file.set(f);
    this.key = crypto.randomUUID();
  }
  pomNames() { return this.poms().map(p => p.name).join(', '); }
  pickPoms(list?: FileList | null) {
    this.error.set('');
    const files = Array.from(list ?? []);
    if (files.length > 10) { this.error.set('At most 10 parent or BOM poms can be added.'); return; }
    if (files.some(f => f.size > 2_000_000)) { this.error.set('Each pom file must be smaller than 2 MB.'); return; }
    this.poms.set(files);
  }
  pickMapping(f?: File | null) {
    this.error.set('');
    if (!f) { this.mapping.set(null); return; }
    if (f.size > 256 * 1024) { this.error.set('The rename mapping file is larger than 256 KB.'); return; }
    this.mapping.set(f);
  }
  size(b: number) { return b > 1048576 ? (b / 1048576).toFixed(1) + ' MB' : Math.ceil(b / 1024) + ' KB'; }

  submit() {
    const f = this.file();
    if (!f || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.api.create(f, this.o, this.key, this.mapping(), this.poms()).subscribe({
      next: j => { this.router.navigate(['/jobs', j.jobId]); },
      error: e => { this.error.set(errorText(e)); this.busy.set(false); }
    });
  }
}
