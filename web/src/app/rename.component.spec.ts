import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { ApiService, RenamePlan } from './api.service';
import { RenameComponent } from './rename.component';

const plan = (over: Partial<RenamePlan> = {}): RenamePlan => ({
  ok: true, dryRun: false, applied: true, auto: true, conflicts: [], warnings: [], moves: [], changes: [],
  movedFiles: 3, changedFiles: 2, replacements: 5, packagesAffected: ['com.old -> com.neu'], classesChanged: 4, ...over
});

describe('RenameComponent', () => {
  let api: jasmine.SpyObj<ApiService>;

  function create(stored: unknown): ComponentFixture<RenameComponent> {
    api = jasmine.createSpyObj<ApiService>('ApiService', ['renameStoredPlan', 'renamePreview', 'renameApply', 'renameDownload', 'renameRetrace']);
    api.renameStoredPlan.and.returnValue(stored as never);
    TestBed.configureTestingModule({ imports: [RenameComponent], providers: [{ provide: ApiService, useValue: api }] });
    const f = TestBed.createComponent(RenameComponent);
    f.componentInstance.jobId = 'JOB-1';
    f.detectChanges();
    return f;
  }

  it('shows the result of a rename chosen at upload', () => {
    const f = create(of(plan()));
    const text = (f.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Applied automatically after the job');
    expect(text).toContain('com.old -> com.neu');
    expect(text).toContain('Download name list');
  });

  it('shows nothing extra when no rename has run (404)', () => {
    const f = create(throwError(() => new HttpErrorResponse({ status: 404 })));
    expect((f.nativeElement as HTMLElement).textContent).not.toContain('Applied automatically');
    expect(f.componentInstance.plan()).toBeNull();
  });

  it('explains that a class row takes the simple name only', () => {
    const f = create(throwError(() => new HttpErrorResponse({ status: 404 })));
    f.componentInstance.classes.set([{ from: 'com.old.Foo', to: 'com.neu.Widget' }]);
    f.detectChanges();
    expect((f.nativeElement as HTMLElement).textContent).toContain('Enter the new simple name only (for example Widget)');
    f.componentInstance.classes.set([{ from: 'com.old.Foo', to: 'Widget' }]);
    f.detectChanges();
    expect((f.nativeElement as HTMLElement).textContent).not.toContain('Enter the new simple name only');
  });
});
