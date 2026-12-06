import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription, timer } from 'rxjs';
import { catchError, switchMap } from 'rxjs/operators';
import { EMPTY } from 'rxjs';
import { ApiService, JobStatus, Page, TERMINAL, errorText } from './api.service';
import { BadgeComponent } from './badge.component';

@Component({
  selector: 'app-jobs',
  standalone: true,
  imports: [RouterLink, BadgeComponent],
  template: `
    <h1>Jobs</h1>
    <p class="muted small">All jobs for the current user, newest first. Refreshes every 3 seconds.</p>
    @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
    @if (data(); as d) {
      @if (!d.items.length && !q() && !status()) {
        <div class="card empty">No jobs yet. <a routerLink="/">Start one</a>.</div>
      } @else {
        <div class="bar">
          <input placeholder="Search by job id or file name" [value]="q()" (input)="search($any($event.target).value)" aria-label="Search jobs" />
          <div class="chips" role="group" aria-label="Filter by status">
            @for (f of filters; track f.label) {
              <button class="chip" [class.on]="status() === f.value" (click)="setStatus(f.value)">{{ f.label }}</button>
            }
          </div>
        </div>
        <table class="tbl">
          <thead><tr><th>Job</th><th>File</th><th>Status</th><th>Progress</th><th>Created</th><th></th></tr></thead>
          <tbody>
            @for (j of d.items; track j.jobId) {
              <tr>
                <td><a [routerLink]="['/jobs', j.jobId]">{{ j.jobId }}</a></td>
                <td>{{ j.fileName }}</td>
                <td><app-badge [value]="j.status" /></td>
                <td><progress [value]="j.progress" max="100" [attr.aria-label]="j.progress + '%'"></progress></td>
                <td>{{ j.createdAt.slice(0, 16).replace('T', ' ') }}</td>
                <td>
                  @if (isDone(j.status)) {
                    @if (confirming() === j.jobId) {
                      <button class="link" (click)="remove(j.jobId)">Confirm delete</button> <button class="link" (click)="confirming.set('')">Keep</button>
                    } @else { <button class="link" (click)="confirming.set(j.jobId)">Delete</button> }
                  }
                </td>
              </tr>
            } @empty { <tr><td colspan="6" class="muted">No jobs match the filter.</td></tr> }
          </tbody>
        </table>
        <div class="pager">
          <button (click)="go(d.page - 1)" [disabled]="d.page === 0">Previous</button>
          <span>Page {{ d.page + 1 }} of {{ d.totalPages || 1 }} · {{ d.totalElements }} jobs</span>
          <button (click)="go(d.page + 1)" [disabled]="d.page + 1 >= d.totalPages">Next</button>
        </div>
      }
    } @else if (!error()) { <p class="muted">Loading…</p> }
  `
})
export class JobsComponent implements OnInit, OnDestroy {
  private api = inject(ApiService);
  data = signal<Page<JobStatus> | null>(null);
  error = signal('');
  q = signal('');
  status = signal('');
  confirming = signal('');
  readonly filters = [
    { label: 'All', value: '' },
    { label: 'Active', value: 'QUEUED,ANALYZING,DECOMPILING,EXTRACTING,RESOLVING_DEPENDENCIES,RECONSTRUCTING,VALIDATING,PACKAGING,CANCEL_REQUESTED' },
    { label: 'Completed', value: 'COMPLETED' }, { label: 'Partial', value: 'PARTIAL_SUCCESS' },
    { label: 'Failed', value: 'FAILED' }, { label: 'Cancelled', value: 'CANCELLED' }];
  private debounce?: ReturnType<typeof setTimeout>;
  private page = 0;
  private sub?: Subscription;

  ngOnInit() {
    this.sub = timer(0, 3000).pipe(switchMap(() => this.api.list(this.page, 20, this.status(), this.q()).pipe(
      catchError(e => { this.error.set(errorText(e)); return EMPTY; })   // keep polling after a failed request
    ))).subscribe(d => { this.data.set(d); this.error.set(''); });
  }
  go(p: number) { this.page = Math.max(p, 0); this.restart(); }
  setStatus(v: string) { this.status.set(v); this.go(0); }
  search(v: string) { this.q.set(v); clearTimeout(this.debounce); this.debounce = setTimeout(() => this.go(0), 300); }
  isDone(st: string) { return TERMINAL.includes(st); }
  remove(id: string) {
    this.confirming.set('');
    this.api.remove(id).subscribe({ next: () => this.restart(), error: e => this.error.set(errorText(e)) });
  }
  private restart() { this.sub?.unsubscribe(); this.ngOnInit(); }
  ngOnDestroy() { this.sub?.unsubscribe(); clearTimeout(this.debounce); }
}
