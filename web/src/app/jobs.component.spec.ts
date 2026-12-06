import { TestBed, discardPeriodicTasks, fakeAsync, tick } from '@angular/core/testing';
import { ActivatedRoute, Router } from '@angular/router';
import { RouterTestingModule } from '@angular/router/testing';
import { of } from 'rxjs';
import { ApiService, JobStatus, Page } from './api.service';
import { JobsComponent } from './jobs.component';
import { FakeAddress, clearRememberedSizes } from './list-test-helpers';

describe('JobsComponent paging', () => {
  let api: jasmine.SpyObj<ApiService>;
  let address: FakeAddress;
  const routeStub: { queryParamMap?: unknown } = {};   // one provider; each create() points it at a new address

  const job = (id: string): JobStatus => ({
    jobId: id, status: 'COMPLETED', currentStage: 'PACKAGING', progress: 100, totalClasses: 1, processedClasses: 1, decompilerEngine: 'VINEFLOWER',
    errorMessage: null, createdAt: '2026-01-01T00:00:00Z', completedAt: '2026-01-01T00:01:00Z', fileName: id + '.jar'
  });
  const jobPage = (page: number, size: number, total: number): Page<JobStatus> =>
    ({ page, size, totalElements: total, totalPages: Math.ceil(total / size), items: total ? [job('j' + page)] : [] });

  function create(initial: Record<string, string> = {}) {
    address = new FakeAddress(initial);
    routeStub.queryParamMap = address.params$;
    address.install(TestBed.inject(Router));
    const fixture = TestBed.createComponent(JobsComponent);
    fixture.detectChanges();
    tick(0);
    fixture.detectChanges();
    return fixture;
  }

  afterEach(clearRememberedSizes);

  beforeEach(async () => {
    clearRememberedSizes();
    api = jasmine.createSpyObj<ApiService>('ApiService', ['list', 'remove']);
    api.list.and.callFake((page, size = 20) => of(jobPage(page, size, 95)));
    await TestBed.configureTestingModule({
      imports: [JobsComponent, RouterTestingModule.withRoutes([])],
      providers: [{ provide: ApiService, useValue: api }, { provide: ActivatedRoute, useValue: routeStub }]
    }).compileComponents();
  });

  it('starts at page 0 with 20 rows and shows the shared pager', fakeAsync(() => {
    const fixture = create();
    expect(api.list).toHaveBeenCalledWith(0, 20, '', '');
    expect(fixture.nativeElement.querySelector('app-pager')).not.toBeNull();
    expect(fixture.nativeElement.textContent).toContain('1–20 of 95');
    fixture.destroy(); discardPeriodicTasks();
  }));

  it('restores page, size, status and search from the address', fakeAsync(() => {
    const fixture = create({ page: '3', size: '50', status: 'FAILED', q: 'abc' });
    expect(api.list).toHaveBeenCalledWith(2, 50, 'FAILED', 'abc');
    expect((fixture.nativeElement.querySelector('input[aria-label="Search jobs"]') as HTMLInputElement).value).toBe('abc');
    expect((fixture.nativeElement.querySelector('.page-size select') as HTMLSelectElement).value).toBe('50');
    fixture.destroy(); discardPeriodicTasks();
  }));

  it('records a selected page in the address and requests it', fakeAsync(() => {
    const fixture = create();
    api.list.calls.reset();
    (fixture.nativeElement.querySelector('[aria-label="Page 3"]') as HTMLButtonElement).click();
    tick(0);
    expect(address.value['page']).toBe('3');
    expect(api.list).toHaveBeenCalledWith(2, 20, '', '');
    fixture.destroy(); discardPeriodicTasks();
  }));

  it('returns to page 0 on size and status changes', fakeAsync(() => {
    const fixture = create({ page: '3' });
    api.list.calls.reset();
    const sizeSelect = fixture.nativeElement.querySelector('.page-size select') as HTMLSelectElement;
    sizeSelect.value = '100'; sizeSelect.dispatchEvent(new Event('change')); tick(0);
    expect(address.value['page']).toBeUndefined();
    expect(address.value['size']).toBe('100');
    expect(api.list).toHaveBeenCalledWith(0, 100, '', '');

    fixture.componentInstance.go(2); tick(0);
    fixture.componentInstance.setStatus('FAILED'); tick(0);
    expect(address.value['page']).toBeUndefined();
    expect(address.value['status']).toBe('FAILED');
    expect(api.list).toHaveBeenCalledWith(0, 100, 'FAILED', '');
    fixture.destroy(); discardPeriodicTasks();
  }));

  it('debounces search into the address with a replaced history entry and returns to page 0', fakeAsync(() => {
    const fixture = create({ page: '3' });
    address.navigations.length = 0;
    fixture.componentInstance.search('a'); tick(100);
    fixture.componentInstance.search('ab'); tick(100);
    expect(address.navigations.length).toBe(0);
    tick(300);
    expect(address.navigations.length).toBe(1);
    expect(address.navigations[0].replaceUrl).toBeTrue();
    expect(address.value['q']).toBe('ab');
    expect(address.value['page']).toBeUndefined();
    expect(api.list).toHaveBeenCalledWith(0, 20, '', 'ab');
    fixture.destroy(); discardPeriodicTasks();
  }));

  it('shows the last page and corrects the address without history when the page is past the end', fakeAsync(() => {
    const fixture = create({ page: '9' });
    expect(address.navigations.at(-1)).toEqual({ queryParams: { page: '5' }, replaceUrl: true });
    expect(api.list).toHaveBeenCalledWith(4, 20, '', '');
    fixture.destroy(); discardPeriodicTasks();
  }));

  it('uses page 0 for an empty result', fakeAsync(() => {
    api.list.and.callFake((page, size = 20) => of(jobPage(page, size, 0)));
    const fixture = create({ page: '4', q: 'zzz' });
    expect(address.navigations.at(-1)).toEqual({ queryParams: { page: null }, replaceUrl: true });
    expect(api.list).toHaveBeenCalledWith(0, 20, '', 'zzz');
    expect(fixture.nativeElement.textContent).toContain('No jobs match');
    fixture.destroy(); discardPeriodicTasks();
  }));

  it('remembers the chosen size and uses it when the address has no size', fakeAsync(() => {
    const first = create();
    const sizeSelect = first.nativeElement.querySelector('.page-size select') as HTMLSelectElement;
    sizeSelect.value = '50'; sizeSelect.dispatchEvent(new Event('change')); tick(0);
    first.destroy(); discardPeriodicTasks();

    api.list.calls.reset();
    const second = create();
    expect(api.list).toHaveBeenCalledWith(0, 50, '', '');
    expect((second.nativeElement.querySelector('.page-size select') as HTMLSelectElement).value).toBe('50');
    second.destroy(); discardPeriodicTasks();
  }));

  it('lets a size in the address win over the remembered size', fakeAsync(() => {
    localStorage.setItem('listPageSize.jobs', '100');
    const fixture = create({ size: '50' });
    expect(api.list).toHaveBeenCalledWith(0, 50, '', '');
    fixture.destroy(); discardPeriodicTasks();
  }));
});
