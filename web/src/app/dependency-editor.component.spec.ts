import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { ApiService, DependencyItem, DependencyOverride } from './api.service';
import { DependencyEditorComponent, EditorRow, fromOverride, rowFromItem, rowProblem, toOverride } from './dependency-editor.component';

const item = (over: Partial<DependencyItem> = {}): DependencyItem => ({
  groupId: 'org.acme', artifactId: 'lib', version: '1.0', dependencyType: 'EXTERNAL', identificationMethod: 'FILE_NAME',
  confidenceLevel: 'PROBABLE', resolutionStatus: 'NOT_IN_REPOSITORY', evidence: 'x', ...over
});
const row = (over: Partial<EditorRow> = {}): EditorRow =>
  ({ action: 'PIN', groupId: 'org.acme', artifactId: 'lib', version: '1.0', replacesGroupId: '', replacesArtifactId: '', ...over });

describe('dependency editor helpers', () => {
  it('accepts valid rows', () => {
    expect(rowProblem(row())).toBeNull();
    expect(rowProblem(row({ action: 'EXCLUDE', groupId: '', version: '' }))).toBeNull();
    expect(rowProblem(row({ version: '1.0.0-RC1+build_2' }))).toBeNull();
  });

  it('names the first problem', () => {
    expect(rowProblem(row({ artifactId: ' ' }))).toContain('Artifact is required');
    expect(rowProblem(row({ groupId: '' }))).toContain('Group is required');
    expect(rowProblem(row({ version: '' }))).toContain('Version is required');
    expect(rowProblem(row({ artifactId: 'a b' }))).toContain('Artifact may only');
    expect(rowProblem(row({ groupId: 'g/../x' }))).toContain('Group may only');
    expect(rowProblem(row({ version: '1<2' }))).toContain('Version may only');
    expect(rowProblem(row({ artifactId: 'a'.repeat(129) }))).toContain('Artifact may only');
  });

  it('turns rows into API objects and back', () => {
    const o = toOverride(row({ groupId: ' org.acme ', replacesArtifactId: 'mystery' }));
    expect(o).toEqual({ action: 'PIN', groupId: 'org.acme', artifactId: 'lib', version: '1.0', replacesGroupId: null, replacesArtifactId: 'mystery' });
    expect(toOverride(row({ action: 'EXCLUDE' })).version).toBeNull();
    expect(fromOverride(o).replacesArtifactId).toBe('mystery');
    expect(fromOverride(o).replacesGroupId).toBe('');
  });

  it('starts from a listed dependency and remembers an entry without coordinates', () => {
    expect(rowFromItem(item())).toEqual(row());
    const r = rowFromItem(item({ groupId: null, version: null, artifactId: 'mystery' }));
    expect(r.groupId).toBe('');
    expect(r.replacesArtifactId).toBe('mystery');
    expect(r.replacesGroupId).toBe('');
  });
});

describe('DependencyEditorComponent', () => {
  let api: jasmine.SpyObj<ApiService>;
  let saved: number;
  let cancelled: number;

  beforeEach(async () => {
    api = jasmine.createSpyObj<ApiService>('ApiService', ['dependencyOverrides', 'saveDependencyOverrides']);
    api.dependencyOverrides.and.returnValue(of([]));
    api.saveDependencyOverrides.and.callFake((_id: string, list: DependencyOverride[]) => of(list));
    await TestBed.configureTestingModule({ imports: [DependencyEditorComponent], providers: [{ provide: ApiService, useValue: api }] }).compileComponents();
  });

  function create(seed: { item: DependencyItem } | null = null): ComponentFixture<DependencyEditorComponent> {
    const f = TestBed.createComponent(DependencyEditorComponent);
    f.componentRef.setInput('jobId', 'job-1');
    f.componentRef.setInput('seed', seed);
    saved = 0; cancelled = 0;
    f.componentInstance.saved.subscribe(() => saved++);
    f.componentInstance.cancel.subscribe(() => cancelled++);
    f.detectChanges();
    return f;
  }
  const el = (f: ComponentFixture<DependencyEditorComponent>) => f.nativeElement as HTMLElement;
  const button = (f: ComponentFixture<DependencyEditorComponent>, text: string) =>
    Array.from(el(f).querySelectorAll('button')).find(b => b.textContent?.includes(text)) as HTMLButtonElement;
  const type = (input: HTMLInputElement, value: string) => { input.value = value; input.dispatchEvent(new Event('input')); };

  it('loads the saved corrections for the job', () => {
    api.dependencyOverrides.and.returnValue(of([{ action: 'EXCLUDE', groupId: null, artifactId: 'mystery', version: null, replacesGroupId: null, replacesArtifactId: null }]));
    const f = create();
    expect(api.dependencyOverrides).toHaveBeenCalledOnceWith('job-1');
    expect(f.componentInstance.rows().length).toBe(1);
    expect(f.componentInstance.rows()[0].action).toBe('EXCLUDE');
  });

  it('starts a correction from the chosen dependency', () => {
    const f = create({ item: item() });
    expect(f.componentInstance.rows()).toEqual([row()]);
    expect(el(f).querySelectorAll('fieldset').length).toBe(1);
  });

  it('adds one correction per chosen dependency and does not duplicate it', () => {
    const f = create({ item: item() });
    f.componentRef.setInput('seed', { item: item() });
    f.detectChanges();
    expect(f.componentInstance.rows().length).toBe(1);
    f.componentRef.setInput('seed', { item: item({ artifactId: 'other' }) });
    f.detectChanges();
    expect(f.componentInstance.rows().length).toBe(2);
  });

  it('adds and removes rows', () => {
    const f = create();
    button(f, 'Add dependency').click(); f.detectChanges();
    expect(el(f).querySelectorAll('fieldset').length).toBe(1);
    button(f, 'Remove').click(); f.detectChanges();
    expect(el(f).querySelectorAll('fieldset').length).toBe(0);
    expect(el(f).textContent).toContain('No corrections yet');
  });

  it('labels every field and shows problems with the field values', () => {
    const f = create();
    button(f, 'Add dependency').click(); f.detectChanges();
    for (const label of ['Action for correction 1', 'Group for correction 1', 'Artifact for correction 1', 'Version for correction 1', 'Remove correction 1'])
      expect(el(f).querySelector(`[aria-label="${label}"]`)).withContext(label).not.toBeNull();
    expect(el(f).querySelector('.err')?.textContent).toContain('Artifact is required');
    expect(button(f, 'Save and re-run').disabled).toBeTrue();
  });

  it('saves the typed values and asks the parent to re-run', () => {
    const f = create();
    button(f, 'Add dependency').click(); f.detectChanges();
    type(el(f).querySelector('[aria-label="Group for correction 1"]') as HTMLInputElement, 'org.example');
    type(el(f).querySelector('[aria-label="Artifact for correction 1"]') as HTMLInputElement, 'example-lib');
    type(el(f).querySelector('[aria-label="Version for correction 1"]') as HTMLInputElement, '1.2.3');
    f.detectChanges();
    expect(button(f, 'Save and re-run').disabled).toBeFalse();
    button(f, 'Save and re-run').click();
    expect(api.saveDependencyOverrides).toHaveBeenCalledOnceWith('job-1',
      [{ action: 'PIN', groupId: 'org.example', artifactId: 'example-lib', version: '1.2.3', replacesGroupId: null, replacesArtifactId: null }]);
    expect(saved).toBe(1);
  });

  it('can save an empty list to clear earlier corrections', () => {
    const f = create();
    button(f, 'Save and re-run').click();
    expect(api.saveDependencyOverrides).toHaveBeenCalledOnceWith('job-1', []);
    expect(saved).toBe(1);
  });

  it('does not save two corrections for the same dependency', () => {
    const f = create({ item: item() });
    button(f, 'Add dependency').click(); f.detectChanges();
    type(el(f).querySelectorAll('[aria-label="Group for correction 2"]')[0] as HTMLInputElement, 'org.acme');
    type(el(f).querySelectorAll('[aria-label="Artifact for correction 2"]')[0] as HTMLInputElement, 'lib');
    type(el(f).querySelectorAll('[aria-label="Version for correction 2"]')[0] as HTMLInputElement, '2.0');
    f.detectChanges();
    expect(f.componentInstance.valid()).toBeFalse();
    expect(button(f, 'Save and re-run').disabled).toBeTrue();
  });

  it('keeps the values and shows the server error when saving fails', () => {
    api.saveDependencyOverrides.and.returnValue(throwError(() => new HttpErrorResponse({ status: 400, error: { code: 'BAD_DEPENDENCY_OVERRIDES', message: 'Correction 1: JDK entries cannot be changed' } })));
    const f = create({ item: item() });
    button(f, 'Save and re-run').click(); f.detectChanges();
    expect(saved).toBe(0);
    expect(el(f).querySelector('.err[role="alert"]')?.textContent).toContain('JDK entries cannot be changed');
    expect(f.componentInstance.rows().length).toBe(1);
    expect(button(f, 'Save and re-run').disabled).toBeFalse();
  });

  it('shows an error when the saved corrections cannot be loaded and still allows adding', () => {
    api.dependencyOverrides.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500, error: { message: 'The saved dependency corrections could not be read' } })));
    const f = create();
    expect(el(f).textContent).toContain('could not be read');
    expect(button(f, 'Add dependency').disabled).toBeFalse();
  });

  it('disables the version for a row that leaves a dependency out', async () => {
    const f = create({ item: item() });
    f.componentInstance.rows.update(rs => [{ ...rs[0], action: 'EXCLUDE' }]);
    f.detectChanges();
    await f.whenStable();
    f.detectChanges();
    expect((el(f).querySelector('[aria-label="Version for correction 1"]') as HTMLInputElement).disabled).toBeTrue();
  });

  it('closes without saving on Cancel', () => {
    const f = create();
    button(f, 'Cancel').click();
    expect(cancelled).toBe(1);
    expect(api.saveDependencyOverrides).not.toHaveBeenCalled();
  });
});
