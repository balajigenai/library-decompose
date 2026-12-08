import { ComponentFixture, TestBed, discardPeriodicTasks, fakeAsync, tick } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, Router } from '@angular/router';
import { RouterTestingModule } from '@angular/router/testing';
import { NEVER, of, throwError } from 'rxjs';
import { ApiService, ClassItem, DependencyPage, JobStatus, Page } from './api.service';
import { JobDetailComponent } from './job-detail.component';
import { FakeAddress, clearRememberedSizes } from './list-test-helpers';

describe('JobDetailComponent list paging', () => {
  let api: jasmine.SpyObj<ApiService>;
  let address: FakeAddress;
  const routeStub: { snapshot: unknown; queryParamMap?: unknown } = { snapshot: { paramMap: { get: () => 'job-1' } } };   // one provider; each create() points it at a new address

  const completedJob: JobStatus = {
    jobId: 'job-1', status: 'COMPLETED', currentStage: 'PACKAGING', progress: 100, totalClasses: 230, processedClasses: 230,
    decompilerEngine: 'VINEFLOWER', errorMessage: null, createdAt: '2026-01-01T00:00:00Z', completedAt: '2026-01-01T00:01:00Z', fileName: 'sample.jar'
  };

  function classItem(className: string, decompilationStatus: string): ClassItem {
    return { className, packageName: 'example', classVersion: 61, decompilationStatus, selectedEngine: 'VINEFLOWER', generatedSourcePath: null, compilationStatus: 'COMPILED' };
  }
  function classPage(page: number, size: number, totalElements: number, totalPages: number, items: ClassItem[] = []): Page<ClassItem> {
    return { page, size, totalElements, totalPages, items };
  }
  function depPage(page: number, size: number, totalElements: number): DependencyPage {
    return { identifiedDependencies: 0, resolvedDependencies: 0, unresolvedDependencies: 0, page, size, totalElements, dependencies: [] };
  }

  function create(initial: Record<string, string>): ComponentFixture<JobDetailComponent> {
    address = new FakeAddress(initial);
    routeStub.queryParamMap = address.params$;
    address.install(TestBed.inject(Router));
    const fixture = TestBed.createComponent(JobDetailComponent);
    fixture.componentInstance.job.set(completedJob);
    fixture.detectChanges();
    return fixture;
  }
  const select = (f: ComponentFixture<JobDetailComponent>, css: string) => f.nativeElement.querySelector(css) as HTMLSelectElement;

  afterEach(clearRememberedSizes);

  beforeEach(async () => {
    clearRememberedSizes();
    api = jasmine.createSpyObj<ApiService>('ApiService', ['status', 'report', 'classes', 'dependencies', 'rerun', 'previousRun', 'jobReport', 'download', 'dependencyOverrides', 'saveDependencyOverrides']);
    api.dependencyOverrides.and.returnValue(of([]));
    api.saveDependencyOverrides.and.returnValue(of([]));
    api.status.and.returnValue(NEVER);
    api.report.and.returnValue(of({}));
    api.classes.and.returnValue(of(classPage(0, 20, 230, 12)));
    api.dependencies.and.returnValue(of(depPage(0, 20, 130)));
    api.jobReport.and.returnValue(of(new Blob(['<html></html>'], { type: 'text/html' })));
    api.download.and.returnValue(of(new Blob(['zip'], { type: 'application/zip' })));
    api.rerun.and.returnValue(of({ jobId: 'job-1', status: 'QUEUED' }));
    api.previousRun.and.returnValue(throwError(() => ({ status: 404 })));
    await TestBed.configureTestingModule({
      imports: [JobDetailComponent, RouterTestingModule.withRoutes([])],
      providers: [{ provide: ApiService, useValue: api }, { provide: ActivatedRoute, useValue: routeStub }]
    }).compileComponents();
  });

  describe('Classes', () => {
    it('starts at page 0 with 20 rows and the selector shows 20', () => {
      const fixture = create({ tab: 'classes' });
      expect(api.classes).toHaveBeenCalledWith('job-1', 0, 20, '', '');
      expect(select(fixture, '.page-size select').value).toBe('20');
      expect(fixture.nativeElement.querySelector('[aria-label="First page"]')).not.toBeNull();
      fixture.destroy();
    });

    it('restores page, size, status and class name from the address and sends them to the API', () => {
      api.classes.and.returnValue(of(classPage(2, 50, 230, 5, [classItem('example.Beta', 'FAILED')])));
      const fixture = create({ tab: 'classes', cpage: '3', csize: '50', cstatus: 'FAILED', cq: 'beta' });
      expect(api.classes).toHaveBeenCalledWith('job-1', 2, 50, 'FAILED', 'beta');
      expect(select(fixture, '.page-size select').value).toBe('50');
      expect(select(fixture, '.bar select').value).toBe('FAILED');
      expect((fixture.nativeElement.querySelector('input[aria-label="Filter classes"]') as HTMLInputElement).value).toBe('beta');
      expect(fixture.nativeElement.textContent).toContain('example.Beta');
      fixture.destroy();
    });

    it('falls back to defaults for unsupported address values', () => {
      const fixture = create({ tab: 'classes', cpage: 'abc', csize: '33', cstatus: 'BOGUS' });
      expect(api.classes).toHaveBeenCalledWith('job-1', 0, 20, '', '');
      expect(fixture.componentInstance.filter()).toBe('');
      fixture.destroy();
    });

    it('records a selected page in the address and requests it with the current size', () => {
      api.classes.and.returnValue(of(classPage(0, 20, 100, 5)));
      const fixture = create({ tab: 'classes' });
      api.classes.calls.reset();
      (fixture.nativeElement.querySelector('[aria-label="Page 4"]') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(address.value['cpage']).toBe('4');
      expect(api.classes).toHaveBeenCalledOnceWith('job-1', 3, 20, '', '');
      fixture.destroy();
    });

    it('returns to page 0 when the page size changes', () => {
      const fixture = create({ tab: 'classes', cpage: '3' });
      api.classes.calls.reset();
      const sizeSelect = select(fixture, '.page-size select');
      sizeSelect.value = '100'; sizeSelect.dispatchEvent(new Event('change')); fixture.detectChanges();
      expect(address.value['csize']).toBe('100');
      expect(address.value['cpage']).toBeUndefined();
      expect(api.classes).toHaveBeenCalledOnceWith('job-1', 0, 100, '', '');
      expect(select(fixture, '.page-size select').value).toBe('100');
      fixture.destroy();
    });

    it('returns to page 0 on a status change and shows the filtered total from the API', () => {
      api.classes.and.callFake((_id, page, size = 20, status = '') =>
        of(status ? classPage(page, size, 45, 3, [classItem('example.Beta', 'FAILED')]) : classPage(page, size, 230, 12)));
      const fixture = create({ tab: 'classes', cpage: '3' });
      api.classes.calls.reset();
      const statusSelect = select(fixture, '.bar select');
      statusSelect.value = 'FAILED'; statusSelect.dispatchEvent(new Event('change')); fixture.detectChanges();
      expect(address.value['cstatus']).toBe('FAILED');
      expect(address.value['cpage']).toBeUndefined();
      expect(api.classes).toHaveBeenCalledOnceWith('job-1', 0, 20, 'FAILED', '');
      expect(fixture.nativeElement.textContent).toContain('1–20 of 45');
      expect(fixture.nativeElement.textContent).toContain('example.Beta');
      fixture.destroy();
    });

    it('debounces the class-name search into the address, then requests page 0 with the search value', fakeAsync(() => {
      const fixture = create({ tab: 'classes', cpage: '3' });
      api.classes.calls.reset(); address.navigations.length = 0;
      const input = fixture.nativeElement.querySelector('input[aria-label="Filter classes"]') as HTMLInputElement;
      for (const text of ['b', 'be', 'bet']) { input.value = text; input.dispatchEvent(new Event('input')); tick(100); }
      expect(address.navigations.length).toBe(0);
      expect(api.classes).not.toHaveBeenCalled();
      tick(300);
      expect(address.navigations.length).toBe(1);
      expect(address.navigations[0].replaceUrl).toBeTrue();
      expect(address.value['cq']).toBe('bet');
      expect(address.value['cpage']).toBeUndefined();
      expect(api.classes).toHaveBeenCalledOnceWith('job-1', 0, 20, '', 'bet');
      expect(fixture.componentInstance.q()).toBe('bet');
      fixture.destroy(); discardPeriodicTasks();
    }));

    it('follows browser Back by requesting the earlier page', () => {
      api.classes.and.returnValue(of(classPage(1, 20, 100, 5)));
      const fixture = create({ tab: 'classes', cpage: '2' });
      (fixture.nativeElement.querySelector('[aria-label="Page 4"]') as HTMLButtonElement).click();
      api.classes.calls.reset();
      address.set({ tab: 'classes', cpage: '2' });
      fixture.detectChanges();
      expect(api.classes).toHaveBeenCalledOnceWith('job-1', 1, 20, '', '');
      fixture.destroy();
    });

    it('shows the last page and corrects the address without history when the page is past the end', () => {
      api.classes.and.callFake((_id, page) => of(classPage(page, 20, 41, 3)));
      const fixture = create({ tab: 'classes', cpage: '9' });
      expect(address.navigations.at(-1)).toEqual({ queryParams: { cpage: '3' }, replaceUrl: true });
      expect(api.classes).toHaveBeenCalledWith('job-1', 2, 20, '', '');
      fixture.destroy();
    });

    it('uses page 0 and corrects the address for an empty list', () => {
      api.classes.and.callFake((_id, page) => of(classPage(page, 20, 0, 0)));
      const fixture = create({ tab: 'classes', cpage: '5' });
      expect(address.navigations.at(-1)).toEqual({ queryParams: { cpage: null }, replaceUrl: true });
      expect(api.classes).toHaveBeenCalledWith('job-1', 0, 20, '', '');
      expect(fixture.nativeElement.textContent).toContain('0 of 0');
      fixture.destroy();
    });
  });

  describe('Dependencies', () => {
    it('starts at page 0 with 20 rows and derives the page count', () => {
      const fixture = create({ tab: 'dependencies' });
      expect(api.dependencies).toHaveBeenCalledWith('job-1', 0, 20);
      expect(fixture.nativeElement.textContent).toContain('1–20 of 130');
      expect(fixture.nativeElement.querySelector('[aria-label="Page 7"]')).not.toBeNull();
      fixture.destroy();
    });

    it('restores page and size from the address and pages independently of Classes', () => {
      api.dependencies.and.returnValue(of(depPage(2, 50, 130)));
      const fixture = create({ tab: 'dependencies', dpage: '3', dsize: '50', cpage: '4', csize: '100' });
      expect(api.dependencies).toHaveBeenCalledWith('job-1', 2, 50);
      api.dependencies.calls.reset();
      (fixture.nativeElement.querySelector('[aria-label="First page"]') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(address.value).toEqual(jasmine.objectContaining({ tab: 'dependencies', dsize: '50', cpage: '4', csize: '100' }));
      expect(address.value['dpage']).toBeUndefined();
      expect(api.dependencies).toHaveBeenCalledOnceWith('job-1', 0, 50);
      expect(api.classes).not.toHaveBeenCalled();
      fixture.destroy();
    });

    it('returns to page 0 when the size changes', () => {
      const fixture = create({ tab: 'dependencies', dpage: '3' });
      api.dependencies.calls.reset();
      const sizeSelect = select(fixture, '.page-size select');
      sizeSelect.value = '50'; sizeSelect.dispatchEvent(new Event('change')); fixture.detectChanges();
      expect(address.value['dsize']).toBe('50');
      expect(address.value['dpage']).toBeUndefined();
      expect(api.dependencies).toHaveBeenCalledOnceWith('job-1', 0, 50);
      fixture.destroy();
    });

    it('shows the last page and corrects the address without history when the page is past the end', () => {
      api.dependencies.and.callFake((_id, page, size = 20) => of(depPage(page, size, 41)));
      const fixture = create({ tab: 'dependencies', dpage: '9' });
      expect(address.navigations.at(-1)).toEqual({ queryParams: { dpage: '3' }, replaceUrl: true });
      expect(api.dependencies).toHaveBeenCalledWith('job-1', 2, 20);
      fixture.destroy();
    });
  });

  it('remembers sizes per list: Classes and Dependencies do not affect each other', () => {
    const first = create({ tab: 'classes' });
    const sizeSelect = select(first, '.page-size select');
    sizeSelect.value = '50'; sizeSelect.dispatchEvent(new Event('change')); first.detectChanges();
    first.destroy();

    api.classes.calls.reset(); api.dependencies.calls.reset();
    const classes = create({ tab: 'classes' });
    expect(api.classes).toHaveBeenCalledWith('job-1', 0, 50, '', '');
    classes.destroy();
    const deps = create({ tab: 'dependencies' });
    expect(api.dependencies).toHaveBeenCalledWith('job-1', 0, 20);
    deps.destroy();
  });

  it('records the active tab in the address and keeps each list position when switching tabs', () => {
    const fixture = create({ tab: 'classes', cpage: '3' });
    fixture.componentInstance.open('dependencies');
    fixture.detectChanges();
    expect(address.value).toEqual({ tab: 'dependencies', cpage: '3' });
    fixture.componentInstance.open('classes');
    fixture.detectChanges();
    expect(address.value).toEqual({ tab: 'classes', cpage: '3' });
    expect(api.classes).toHaveBeenCalledTimes(1);
    fixture.destroy();
  });

  describe('Re-run with repair', () => {
    function createWith(status: string): ComponentFixture<JobDetailComponent> {
      address = new FakeAddress({ tab: 'validation' });
      routeStub.queryParamMap = address.params$;
      address.install(TestBed.inject(Router));
      const fixture = TestBed.createComponent(JobDetailComponent);
      fixture.componentInstance.job.set({ ...completedJob, status });
      fixture.componentInstance.validation.set({ buildStatus: 'COMPILATION', compilerErrors: [{}, {}, {}, {}] });
      fixture.detectChanges();
      return fixture;
    }
    const rerunButton = (f: ComponentFixture<JobDetailComponent>) =>
      Array.from(f.nativeElement.querySelectorAll('button')).find(b => (b as HTMLElement).textContent?.includes('Re-run with repair')) as HTMLButtonElement | undefined;

    it('is offered only for partially successful and failed jobs', () => {
      for (const [status, shown] of [['PARTIAL_SUCCESS', true], ['FAILED', true], ['COMPLETED', false], ['QUEUED', false], ['ANALYZING', false], ['CANCELLED', false]] as const) {
        const fixture = createWith(status);
        expect(!!rerunButton(fixture)).withContext(status).toBe(shown);
        fixture.destroy();
      }
    });

    it('starts a re-run, clears the old results and shows the job as queued', () => {
      const fixture = createWith('PARTIAL_SUCCESS');
      rerunButton(fixture)!.click();
      fixture.detectChanges();
      expect(api.rerun).toHaveBeenCalledOnceWith('job-1');
      expect(fixture.componentInstance.validation()).toBeNull();
      expect(fixture.componentInstance.job()?.status).toBe('QUEUED');
      expect(rerunButton(fixture)).toBeUndefined();
      fixture.destroy();
    });

    it('keeps the old results and shows the error when the request is refused', () => {
      api.rerun.and.returnValue(throwError(() => new HttpErrorResponse({ status: 409, error: { code: 'JOB_NOT_RETRYABLE', message: 'Only partially successful or failed jobs can be re-run' } })));
      const fixture = createWith('PARTIAL_SUCCESS');
      rerunButton(fixture)!.click();
      fixture.detectChanges();
      expect(fixture.componentInstance.validation()).not.toBeNull();
      expect(fixture.nativeElement.querySelector('.err')?.textContent).toContain('re-run');
      expect(rerunButton(fixture)?.disabled).toBeFalse();
      fixture.destroy();
    });

    it('shows the previous and the new result side by side', () => {
      const fixture = createWith('PARTIAL_SUCCESS');
      fixture.componentInstance.previousRun.set({ status: 'FAILED', buildStatus: 'COMPILATION', compilerErrors: 12, recordedAt: '2026-12-06T10:00:00Z' });
      fixture.detectChanges();
      const text = (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
      expect(text).toContain('Previous: FAILED, build COMPILATION, 12 compiler errors');
      expect(text).toContain('Now: PARTIAL_SUCCESS, build COMPILATION, 4 compiler errors');
      fixture.destroy();
    });

    it('shows nothing about a previous run when there is none', () => {
      const fixture = createWith('PARTIAL_SUCCESS');
      expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Compared with the previous run');
      fixture.destroy();
    });
  });

  describe('Dependency editor', () => {
    const unresolved: DependencyPage = {
      identifiedDependencies: 1, resolvedDependencies: 0, unresolvedDependencies: 2, page: 0, size: 20, totalElements: 2,
      dependencies: [
        { groupId: null, artifactId: 'mystery', version: null, dependencyType: 'EXTERNAL', identificationMethod: 'FILE_NAME', confidenceLevel: 'UNRESOLVED', resolutionStatus: 'UNRESOLVED_COORDINATES', evidence: 'x' },
        { groupId: 'java.base', artifactId: 'java.base', version: null, dependencyType: 'JDK', identificationMethod: 'JDEPS', confidenceLevel: 'CONFIRMED', resolutionStatus: 'NOT_APPLICABLE', evidence: 'jdeps' }]
    };
    function createWith(status: string): ComponentFixture<JobDetailComponent> {
      api.dependencies.and.returnValue(of(unresolved));
      address = new FakeAddress({ tab: 'dependencies' });
      routeStub.queryParamMap = address.params$;
      address.install(TestBed.inject(Router));
      const fixture = TestBed.createComponent(JobDetailComponent);
      fixture.componentInstance.job.set({ ...completedJob, status });
      fixture.detectChanges();
      return fixture;
    }
    const text = (f: ComponentFixture<JobDetailComponent>, t: string) =>
      Array.from(f.nativeElement.querySelectorAll('button')).find(b => (b as HTMLElement).textContent?.trim() === t) as HTMLButtonElement | undefined;

    it('is offered only for jobs that can be re-run', () => {
      for (const [status, shown] of [['PARTIAL_SUCCESS', true], ['FAILED', true], ['COMPLETED', false], ['CANCELLED', false]] as const) {
        const fixture = createWith(status);
        expect(!!text(fixture, 'Edit dependencies')).withContext(status).toBe(shown);
        expect(!!text(fixture, 'Edit')).withContext(status).toBe(shown);
        fixture.destroy();
      }
    });

    it('offers Edit on listed dependencies but not on JDK entries', () => {
      const fixture = createWith('PARTIAL_SUCCESS');
      expect(fixture.nativeElement.querySelectorAll('button.link').length).toBe(1);
      fixture.destroy();
    });

    it('opens the editor from a row, saves and starts the re-run', () => {
      const fixture = createWith('PARTIAL_SUCCESS');
      text(fixture, 'Edit')!.click();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('app-dependency-editor')).not.toBeNull();
      expect(api.dependencyOverrides).toHaveBeenCalledOnceWith('job-1');
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelectorAll('app-dependency-editor fieldset').length).toBe(1);
      fixture.componentInstance.saveCorrections();
      fixture.detectChanges();
      expect(api.rerun).toHaveBeenCalledOnceWith('job-1');
      expect(fixture.componentInstance.editing()).toBeFalse();
      fixture.destroy();
    });

    it('closes the editor without a re-run on Cancel', () => {
      const fixture = createWith('PARTIAL_SUCCESS');
      text(fixture, 'Edit dependencies')!.click();
      fixture.detectChanges();
      text(fixture, 'Cancel')!.click();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('app-dependency-editor')).toBeNull();
      expect(api.rerun).not.toHaveBeenCalled();
      fixture.destroy();
    });
  });

  describe('Report downloads', () => {
    function createFinished(status: string): ComponentFixture<JobDetailComponent> {
      address = new FakeAddress({});
      routeStub.queryParamMap = address.params$;
      address.install(TestBed.inject(Router));
      const fixture = TestBed.createComponent(JobDetailComponent);
      fixture.componentInstance.job.set({ ...completedJob, status });
      fixture.detectChanges();
      return fixture;
    }
    const reportButtons = (f: ComponentFixture<JobDetailComponent>) =>
      (Array.from(f.nativeElement.querySelectorAll('.actions button')) as HTMLButtonElement[]).filter(b => b.textContent?.includes('Report ('));

    it('is offered for finished jobs and not for unfinished ones', () => {
      for (const [status, count] of [['COMPLETED', 2], ['PARTIAL_SUCCESS', 2], ['FAILED', 2], ['CANCELLED', 2], ['QUEUED', 0], ['VALIDATING', 0]] as const) {
        const fixture = createFinished(status);
        expect(reportButtons(fixture).length).withContext(status).toBe(count);
        fixture.destroy();
      }
    });

    it('requests the chosen format and saves it under the job name', () => {
      const click = spyOn(HTMLAnchorElement.prototype, 'click').and.stub();
      spyOn(URL, 'createObjectURL').and.returnValue('blob:x');
      spyOn(URL, 'revokeObjectURL');
      const fixture = createFinished('PARTIAL_SUCCESS');
      reportButtons(fixture)[1].click();
      expect(api.jobReport).toHaveBeenCalledOnceWith('job-1', 'json');
      expect(click).toHaveBeenCalledTimes(1);
      expect(fixture.componentInstance.busy()).toBeFalse();
      reportButtons(fixture)[0].click();
      expect(api.jobReport).toHaveBeenCalledWith('job-1', 'html');
      fixture.destroy();
    });

    it('shows the server message when the download is refused', async () => {
      const body = new Blob([JSON.stringify({ code: 'REPORT_NOT_READY', message: 'The report is available when the job has finished' })]);
      api.jobReport.and.returnValue(throwError(() => new HttpErrorResponse({ status: 409, error: body })));
      const fixture = createFinished('FAILED');
      reportButtons(fixture)[0].click();
      await new Promise(r => setTimeout(r, 25));   // the blob body is read asynchronously
      expect(fixture.componentInstance.error()).toContain('REPORT_NOT_READY');
      expect(fixture.componentInstance.busy()).toBeFalse();
      fixture.destroy();
    });
  });

  describe('Project download reports choice', () => {
    function createDone(): ComponentFixture<JobDetailComponent> {
      address = new FakeAddress({});
      routeStub.queryParamMap = address.params$;
      address.install(TestBed.inject(Router));
      const fixture = TestBed.createComponent(JobDetailComponent);
      fixture.componentInstance.job.set({ ...completedJob, status: 'COMPLETED' });
      fixture.detectChanges();
      return fixture;
    }
    const button = (f: ComponentFixture<JobDetailComponent>) =>
      (Array.from(f.nativeElement.querySelectorAll('.actions button')) as HTMLButtonElement[]).find(b => b.textContent?.includes('Download project'))!;

    it('includes the reports by default', () => {
      spyOn(HTMLAnchorElement.prototype, 'click').and.stub();
      spyOn(URL, 'createObjectURL').and.returnValue('blob:x');
      spyOn(URL, 'revokeObjectURL');
      const fixture = createDone();
      const radios = fixture.nativeElement.querySelectorAll('input[name="dlreports"]') as NodeListOf<HTMLInputElement>;
      expect(radios.length).toBe(2);
      expect(radios[0].checked).toBeTrue();
      button(fixture).click();
      expect(api.download).toHaveBeenCalledOnceWith('job-1', true);
      fixture.destroy();
    });

    it('asks the server to leave the reports out when excluded', () => {
      spyOn(HTMLAnchorElement.prototype, 'click').and.stub();
      spyOn(URL, 'createObjectURL').and.returnValue('blob:x');
      spyOn(URL, 'revokeObjectURL');
      const fixture = createDone();
      const radios = fixture.nativeElement.querySelectorAll('input[name="dlreports"]') as NodeListOf<HTMLInputElement>;
      radios[1].click();
      fixture.detectChanges();
      expect(fixture.componentInstance.includeReports()).toBeFalse();
      expect((fixture.nativeElement as HTMLElement).textContent).toContain('README in the project still refers to the reports');
      button(fixture).click();
      expect(api.download).toHaveBeenCalledOnceWith('job-1', false);
      fixture.destroy();
    });
  });
});
