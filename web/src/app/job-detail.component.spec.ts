import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { RouterTestingModule } from '@angular/router/testing';
import { NEVER, of } from 'rxjs';
import { ApiService, ClassItem, JobStatus, Page } from './api.service';
import { JobDetailComponent } from './job-detail.component';

describe('JobDetailComponent Classes pagination', () => {
  let api: jasmine.SpyObj<ApiService>;

  const completedJob: JobStatus = {
    jobId: 'job-1',
    status: 'COMPLETED',
    currentStage: 'PACKAGING',
    progress: 100,
    totalClasses: 230,
    processedClasses: 230,
    decompilerEngine: 'VINEFLOWER',
    errorMessage: null,
    createdAt: '2026-01-01T00:00:00Z',
    completedAt: '2026-01-01T00:01:00Z',
    fileName: 'sample.jar'
  };

  function classItem(className: string, decompilationStatus: string): ClassItem {
    return {
      className,
      packageName: 'example',
      classVersion: 61,
      decompilationStatus,
      selectedEngine: 'VINEFLOWER',
      generatedSourcePath: null,
      compilationStatus: 'COMPILED'
    };
  }

  function classPage(page: number, size: number, totalElements: number, totalPages: number, items: ClassItem[] = []): Page<ClassItem> {
    return { page, size, totalElements, totalPages, items };
  }

  beforeEach(async () => {
    api = jasmine.createSpyObj<ApiService>('ApiService', ['status', 'report', 'classes']);
    api.status.and.returnValue(NEVER);
    api.report.and.returnValue(of({}));
    api.classes.and.returnValue(of(classPage(0, 20, 230, 12)));

    await TestBed.configureTestingModule({
      imports: [JobDetailComponent, RouterTestingModule.withRoutes([])],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: { get: () => 'job-1' } } } }
      ]
    }).compileComponents();
  });

  function createFixture(page: Page<ClassItem> | null = classPage(2, 20, 230, 12)): ComponentFixture<JobDetailComponent> {
    const fixture = TestBed.createComponent(JobDetailComponent);
    fixture.componentInstance.job.set(completedJob);
    fixture.componentInstance.tab.set('classes');
    if (page) fixture.componentInstance.classes.set(page);
    fixture.detectChanges();
    return fixture;
  }

  it('loads the initial Classes page with the selected size', () => {
    const fixture = createFixture(null);

    fixture.componentInstance.open('classes');

    expect(api.classes).toHaveBeenCalledWith('job-1', 0, 20);
    fixture.destroy();
  });

  it('requests a selected page with the current page size', () => {
    const fixture = createFixture();
    api.classes.calls.reset();

    fixture.nativeElement.querySelector('[aria-label="Page 4"]').click();

    expect(api.classes).toHaveBeenCalledWith('job-1', 3, 20);
    fixture.destroy();
  });

  it('shows the size used by the first request in the rows-per-page selector', () => {
    const fixture = createFixture(classPage(0, 20, 230, 12));
    const sizeSelect = fixture.nativeElement.querySelector('.page-size select') as HTMLSelectElement;

    expect(fixture.componentInstance.classPageSize()).toBe(20);
    expect(sizeSelect.value).toBe('20');
    fixture.destroy();
  });

  it('keeps the selector at the chosen size after the page reloads', () => {
    api.classes.and.returnValue(of(classPage(0, 50, 230, 5)));
    const fixture = createFixture(classPage(0, 20, 230, 12));
    const sizeSelect = fixture.nativeElement.querySelector('.page-size select') as HTMLSelectElement;

    sizeSelect.value = '50';
    sizeSelect.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    expect(api.classes).toHaveBeenCalledWith('job-1', 0, 50);
    expect((fixture.nativeElement.querySelector('.page-size select') as HTMLSelectElement).value).toBe('50');
    fixture.destroy();
  });

  it('resets to page zero on page-size and status-filter changes while filtering only the current page', () => {
    const items = [classItem('example.Alpha', 'SUCCESS'), classItem('example.Beta', 'FAILED')];
    api.classes.and.returnValue(of(classPage(0, 100, 230, 3, items)));
    const fixture = createFixture();
    const sizeSelect = fixture.nativeElement.querySelector('.page-size select') as HTMLSelectElement;
    api.classes.calls.reset();

    sizeSelect.value = '100';
    sizeSelect.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    expect(api.classes).toHaveBeenCalledWith('job-1', 0, 100);
    expect(fixture.componentInstance.classPageSize()).toBe(100);

    const statusSelect = fixture.nativeElement.querySelector('.bar select') as HTMLSelectElement;
    statusSelect.value = 'FAILED';
    statusSelect.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    expect(api.classes).toHaveBeenCalledTimes(2);
    expect(api.classes).toHaveBeenCalledWith('job-1', 0, 100);
    expect(fixture.componentInstance.filter()).toBe('FAILED');
    expect(fixture.componentInstance.visibleClasses().map(item => item.className)).toEqual(['example.Beta']);

    fixture.componentInstance.q.set('beta');
    expect(fixture.componentInstance.visibleClasses().map(item => item.className)).toEqual(['example.Beta']);
    expect(api.classes).toHaveBeenCalledTimes(2);
    fixture.destroy();
  });
});
