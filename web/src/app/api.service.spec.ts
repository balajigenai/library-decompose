import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApiService } from './api.service';

describe('ApiService classes request', () => {
  let api: ApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(ApiService);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('sends only page and size when there is no filter', () => {
    api.classes('job-1', 2, 50).subscribe();
    const req = http.expectOne(r => r.url.endsWith('/job-1/classes'));
    expect(req.request.params.keys().sort()).toEqual(['page', 'size']);
    expect(req.request.params.get('size')).toBe('50');
    req.flush({});
  });

  it('adds status and q when they are set', () => {
    api.classes('job-1', 0, 20, 'FAILED', 'beta').subscribe();
    const req = http.expectOne(r => r.url.endsWith('/job-1/classes'));
    expect(req.request.params.get('status')).toBe('FAILED');
    expect(req.request.params.get('q')).toBe('beta');
    req.flush({});
  });
});

describe('ApiService re-run requests', () => {
  it('posts the re-run and reads the previous run', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const api = TestBed.inject(ApiService);
    const http = TestBed.inject(HttpTestingController);
    api.rerun('job-1').subscribe();
    const post = http.expectOne(r => r.url.endsWith('/job-1/rerun'));
    expect(post.request.method).toBe('POST');
    post.flush({ jobId: 'job-1', status: 'QUEUED' });
    api.previousRun('job-1').subscribe();
    const get = http.expectOne(r => r.url.endsWith('/job-1/previous-run'));
    expect(get.request.method).toBe('GET');
    get.flush({ status: 'FAILED', buildStatus: null, compilerErrors: null, recordedAt: 'x' });
    http.verify();
  });
});

describe('ApiService report download', () => {
  it('asks for the chosen format as a blob', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const api = TestBed.inject(ApiService);
    const http = TestBed.inject(HttpTestingController);
    api.jobReport('job-1', 'json').subscribe();
    const req = http.expectOne(r => r.url.endsWith('/job-1/report'));
    expect(req.request.params.get('format')).toBe('json');
    expect(req.request.responseType).toBe('blob');
    req.flush(new Blob(['{}']));
    http.verify();
  });
});
