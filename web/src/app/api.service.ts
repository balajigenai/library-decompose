import { HttpClient, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface JobCreated { jobId: string; status: string; fileName: string; createdAt: string; }
export interface JobStatus {
  jobId: string; status: string; currentStage: string; progress: number; totalClasses: number; processedClasses: number;
  decompilerEngine: string | null; errorMessage: string | null; createdAt: string; completedAt: string | null; fileName: string | null;
}
export interface PreviousRun { status: string; buildStatus: string | null; compilerErrors: number | null; recordedAt: string; }
export interface Page<T> { items: T[]; page: number; size: number; totalElements: number; totalPages: number; }
export interface ClassItem {
  className: string; packageName: string; classVersion: number | null; decompilationStatus: string;
  selectedEngine: string | null; generatedSourcePath: string | null; compilationStatus: string | null;
}
export interface DependencyItem {
  groupId: string | null; artifactId: string | null; version: string | null; dependencyType: string;
  identificationMethod: string; confidenceLevel: string; resolutionStatus: string; evidence: string;
}
export interface DependencyPage {
  identifiedDependencies: number; resolvedDependencies: number; unresolvedDependencies: number;
  page: number; size: number; totalElements: number; dependencies: DependencyItem[];
}
export interface DependencyOverride {
  action: 'PIN' | 'EXCLUDE'; groupId: string | null; artifactId: string | null; version: string | null;
  replacesGroupId: string | null; replacesArtifactId: string | null;
}
export interface RenameMapping { packages: { from: string; to: string }[]; classes: { from: string; to: string }[]; }
export interface RenamePlan {
  ok: boolean; dryRun: boolean; applied?: boolean; conflicts: string[]; warnings: string[];
  moves: { from: string; to: string }[]; changes: { path: string; replacements: number }[];
  movedFiles: number; changedFiles: number; replacements: number;
  auto?: boolean; packagesAffected?: string[]; classesChanged?: number;
  verification?: { status: string; errors?: number; note?: string };
}
export interface UploadOptions {
  decompilerStrategy: string; buildTool: string; validationEnabled: boolean; fallbackEnabled: boolean;
  includeNestedJars: boolean; repair: boolean; maxRepairClasses: number; licenseBasis: string; approvalReference: string;
}
export interface StageItem { stage: string; status: string; startTime: string; endTime: string | null; durationMs: number | null; attempt: number; error: string | null; }
export interface AlternateSource { engine: string; status: string; issues: string[]; source: string; }
export interface AuditItem { event: string; jobId: string | null; detail: string | null; at: string; }
export interface ApiError { code?: string; message?: string; status?: number; }

export const PIPELINE = ['QUEUED', 'ANALYZING', 'DECOMPILING', 'EXTRACTING', 'RESOLVING_DEPENDENCIES', 'RECONSTRUCTING', 'VALIDATING', 'PACKAGING'];
export const TERMINAL = ['COMPLETED', 'PARTIAL_SUCCESS', 'FAILED', 'CANCELLED'];

const OWNER_KEY = 'jarrecon.owner';

export function ownerId(): string {
  try { return localStorage.getItem(OWNER_KEY) || 'demo-user'; } catch { return 'demo-user'; }
}
export function setOwnerId(v: string) { try { localStorage.setItem(OWNER_KEY, v.trim() || 'demo-user'); } catch { /* storage blocked */ } }

/** Adds the owner header the API uses to scope jobs. Replace with a real auth token when the API gets one. */
export const ownerInterceptor: HttpInterceptorFn = (req, next) =>
  next(req.url.startsWith('/api/') ? req.clone({ setHeaders: { 'X-Owner-Id': ownerId() } }) : req);

export function errorText(e: unknown): string {
  if (e instanceof HttpErrorResponse) {
    const b = e.error as ApiError | null;
    if (b && typeof b === 'object' && b.message) return `${b.message}${b.code ? ' (' + b.code + ')' : ''}`;
    if (e.status === 0) return 'Cannot reach the API. Is the backend running?';
    return `${e.status} ${e.statusText}`;
  }
  return String(e);
}

@Injectable({ providedIn: 'root' })
export class ApiService {
  private http = inject(HttpClient);
  private base = '/api/v1/jobs';

  create(file: File, o: UploadOptions, idempotencyKey: string, renameMapping?: File | null, parentPoms?: File[]): Observable<JobCreated> {
    const f = new FormData();
    f.append('file', file, file.name);
    f.append('decompilerStrategy', o.decompilerStrategy);
    f.append('buildTool', o.buildTool);
    f.append('validationEnabled', String(o.validationEnabled));
    f.append('fallbackEnabled', String(o.fallbackEnabled));
    f.append('includeNestedJars', String(o.includeNestedJars));
    f.append('repair', String(o.repair));
    if (o.maxRepairClasses > 0) f.append('maxRepairClasses', String(o.maxRepairClasses));
    if (o.licenseBasis) f.append('licenseBasis', o.licenseBasis);
    if (o.approvalReference) f.append('approvalReference', o.approvalReference);
    if (renameMapping) f.append('renameMapping', renameMapping, renameMapping.name);
    for (const p of parentPoms ?? []) f.append('parentPoms', p, p.name);
    return this.http.post<JobCreated>(this.base, f, { headers: { 'Idempotency-Key': idempotencyKey } });
  }
  list(page: number, size = 20, status = '', q = '') {
    const params: Record<string, string | number> = { page, size };
    if (status) params['status'] = status;
    if (q.trim()) params['q'] = q.trim();
    return this.http.get<Page<JobStatus>>(this.base, { params });
  }
  status(id: string) { return this.http.get<JobStatus>(`${this.base}/${id}`); }
  report(id: string, name: 'analysis' | 'decompilation' | 'validation' | 'equivalence') { return this.http.get<any>(`${this.base}/${id}/${name}`); }
  classes(id: string, page: number, size = 20, status = '', q = '') {
    const params: Record<string, string | number> = { page, size };
    if (status) params['status'] = status;
    if (q) params['q'] = q;
    return this.http.get<Page<ClassItem>>(`${this.base}/${id}/classes`, { params });
  }
  dependencies(id: string, page: number, size = 20) { return this.http.get<DependencyPage>(`${this.base}/${id}/dependencies`, { params: { page, size } }); }
  dependencyOverrides(id: string) { return this.http.get<DependencyOverride[]>(`${this.base}/${id}/dependency-overrides`); }
  saveDependencyOverrides(id: string, list: DependencyOverride[]) { return this.http.put<DependencyOverride[]>(`${this.base}/${id}/dependency-overrides`, list); }
  alternate(id: string, path: string, engine: string) { return this.http.get<AlternateSource>(`${this.base}/${id}/source/alternate`, { params: { path, engine } }); }
  renamePreview(id: string, m: RenameMapping) { return this.http.post<RenamePlan>(`${this.base}/${id}/rename/preview`, m); }
  renameApply(id: string, m: RenameMapping, verify: boolean) { return this.http.post<RenamePlan>(`${this.base}/${id}/rename`, m, { params: { verify } }); }
  renameRetrace(id: string) { return this.http.get(`${this.base}/${id}/rename/retrace`, { responseType: 'blob' }); }
  renameStoredPlan(id: string) { return this.http.get<RenamePlan>(`${this.base}/${id}/rename/plan`); }
  renameDownload(id: string) { return this.http.get(`${this.base}/${id}/rename/download`, { responseType: 'blob' }); }
  stages(id: string) { return this.http.get<StageItem[]>(`${this.base}/${id}/stages`); }
  source(id: string, path: string) { return this.http.get(`${this.base}/${id}/source`, { params: { path }, responseType: 'text' }); }
  remove(id: string) { return this.http.delete<void>(`${this.base}/${id}`); }
  audit(jobId: string) { return this.http.get<Page<AuditItem>>('/api/v1/audit', { params: { jobId, size: 50 } }); }
  rerun(id: string) { return this.http.post<{ jobId: string; status: string }>(`${this.base}/${id}/rerun`, {}); }
  previousRun(id: string) { return this.http.get<PreviousRun>(`${this.base}/${id}/previous-run`); }
  cancel(id: string) { return this.http.post<any>(`${this.base}/${id}/cancel`, {}); }
  jobReport(id: string, format: 'html' | 'json') { return this.http.get(`${this.base}/${id}/report`, { params: { format }, responseType: 'blob' }); }
  download(id: string, reports = true) {
    return this.http.get(`${this.base}/${id}/download`, { params: reports ? {} : { reports: false }, responseType: 'blob' });
  }

}
