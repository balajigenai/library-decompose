package com.zolkric.jarreconstructor.api.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.zolkric.jarreconstructor.api.exception.ApiException;
import com.zolkric.jarreconstructor.api.request.JobOptions;
import com.zolkric.jarreconstructor.api.request.ListFilter;
import com.zolkric.jarreconstructor.api.response.*;
import com.zolkric.jarreconstructor.audit.AuditService;
import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import com.zolkric.jarreconstructor.decompiler.compare.EngineCompareService;
import com.zolkric.jarreconstructor.job.domain.ClassInventory;
import com.zolkric.jarreconstructor.job.domain.DependencyInventory;
import com.zolkric.jarreconstructor.job.domain.JobStatus;
import com.zolkric.jarreconstructor.job.domain.ProcessingStage;
import com.zolkric.jarreconstructor.job.repository.ProcessingStageRepository;
import com.zolkric.jarreconstructor.job.domain.ReconstructionJob;
import com.zolkric.jarreconstructor.job.repository.ClassInventoryRepository;
import com.zolkric.jarreconstructor.job.repository.DependencyInventoryRepository;
import com.zolkric.jarreconstructor.job.service.JobIntakeService;
import com.zolkric.jarreconstructor.job.service.JobService;
import com.zolkric.jarreconstructor.rename.RenamePlanner;
import com.zolkric.jarreconstructor.rename.RenameService;
import com.zolkric.jarreconstructor.security.OwnerResolver;
import com.zolkric.jarreconstructor.storage.SourceReader;
import com.zolkric.jarreconstructor.storage.StorageService;
import com.zolkric.jarreconstructor.validation.reporting.ReportService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/jobs")
@ConditionalOnExpression("'${jarrecon.mode}' != 'worker'")
public class JobController {
    private static final Logger AUDIT = LoggerFactory.getLogger("AUDIT");

    private final JobIntakeService intake;
    private final JobService jobService;
    private final OwnerResolver owners;
    private final StorageService storage;
    private final ReportService reports;
    private final ClassInventoryRepository classes;
    private final DependencyInventoryRepository deps;
    private final JarReconProperties props;
    private final AuditService audit;
    private final ProcessingStageRepository stages;
    private final SourceReader sources;
    private final EngineCompareService compare;
    private final RenameService renamer;

    public JobController(JobIntakeService intake, JobService jobService, OwnerResolver owners, StorageService storage,
                         ReportService reports, ClassInventoryRepository classes, DependencyInventoryRepository deps,
                         JarReconProperties props, AuditService audit, ProcessingStageRepository stages, SourceReader sources,
                         EngineCompareService compare, RenameService renamer) {
        this.compare = compare;
        this.renamer = renamer;
        this.audit = audit; this.stages = stages; this.sources = sources;
        this.intake = intake; this.jobService = jobService; this.owners = owners; this.storage = storage;
        this.reports = reports; this.classes = classes; this.deps = deps; this.props = props;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<JobCreatedResponse> create(
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "AUTO") String decompilerStrategy,
            @RequestParam(defaultValue = "MAVEN") String buildTool,
            @RequestParam(defaultValue = "true") boolean validationEnabled,
            @RequestParam(defaultValue = "true") boolean fallbackEnabled,
            @RequestParam(defaultValue = "true") boolean includeNestedJars,
            @RequestParam(defaultValue = "true") boolean repair,
            @RequestParam(defaultValue = "0") int maxRepairClasses,
            @RequestParam(required = false) String licenseBasis,
            @RequestParam(required = false) String approvalReference,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest req) throws IOException {
        String owner = owners.resolve(req);
        ReconstructionJob j = intake.submit(owner, idempotencyKey, file,
                new JobOptions(decompilerStrategy, buildTool, validationEnabled, fallbackEnabled, includeNestedJars, repair, maxRepairClasses),
                licenseBasis, approvalReference);
        AUDIT.info("event=JOB_CREATED owner={} job={} sha256={} basis={} approval={}", owner, j.jobId, j.fileChecksum,
                j.licenseBasis, j.approvalReference);
        audit.record(owner, j.jobId, "JOB_CREATED", "sha256=" + j.fileChecksum + " file=" + j.originalFilename + " basis=" + j.licenseBasis
                + " approval=" + j.approvalReference + " repair=" + j.repairEnabled);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new JobCreatedResponse(j.jobId, j.jobStatus.name(), j.originalFilename, j.createdAt));
    }

    @GetMapping
    public PageResponse<JobStatusResponse> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
                                                @RequestParam(required = false) String status, @RequestParam(required = false) String q,
                                                HttpServletRequest req) {
        List<JobStatus> statuses;
        try { statuses = ListFilter.statuses(status); }
        catch (IllegalArgumentException e) { throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_STATUS", e.getMessage()); }
        Page<ReconstructionJob> p = jobService.search(owners.resolve(req), statuses, ListFilter.likePattern(q),
                PageRequest.of(Math.max(page, 0), clamp(size)));
        List<JobStatusResponse> items = p.getContent().stream().map(JobController::toStatus).toList();
        return new PageResponse<>(items, p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages());
    }

    private static JobStatusResponse toStatus(ReconstructionJob j) {
        return new JobStatusResponse(j.jobId, j.jobStatus.name(), j.currentStage, j.progressPercentage, j.totalClasses,
                j.processedClasses, j.decompilerEngine, j.errorMessage, j.createdAt, j.completedAt, j.originalFilename);
    }

    @GetMapping("/{jobId}")
    public JobStatusResponse status(@PathVariable String jobId, HttpServletRequest req) {
        ReconstructionJob j = jobService.getForOwner(jobId, owners.resolve(req));
        return toStatus(j);
    }

    @GetMapping("/{jobId}/analysis")
    public JsonNode analysis(@PathVariable String jobId, HttpServletRequest req) { return report(jobId, req, "analysis.json"); }

    @GetMapping("/{jobId}/decompilation")
    public JsonNode decompilation(@PathVariable String jobId, HttpServletRequest req) { return report(jobId, req, "decompilation.json"); }

    @GetMapping("/{jobId}/validation")
    public JsonNode validation(@PathVariable String jobId, HttpServletRequest req) { return report(jobId, req, "validation.json"); }

    @GetMapping("/{jobId}/equivalence")
    public JsonNode equivalence(@PathVariable String jobId, HttpServletRequest req) { return report(jobId, req, "equivalence.json"); }

    @GetMapping("/{jobId}/classes")
    public PageResponse<ClassItem> classes(@PathVariable String jobId, @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "50") int size, HttpServletRequest req) {
        ReconstructionJob j = jobService.getForOwner(jobId, owners.resolve(req));
        Page<ClassInventory> p = classes.findByJobId(j.id, PageRequest.of(Math.max(page, 0), clamp(size)));
        List<ClassItem> items = p.getContent().stream().map(c -> new ClassItem(c.className, c.packageName, c.classVersion,
                c.decompilationStatus, c.selectedEngine, c.generatedSourcePath, c.compilationStatus)).toList();
        return new PageResponse<>(items, p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages());
    }

    @GetMapping("/{jobId}/dependencies")
    public Map<String, Object> dependencies(@PathVariable String jobId, @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "50") int size, HttpServletRequest req) {
        ReconstructionJob j = jobService.getForOwner(jobId, owners.resolve(req));
        List<DependencyInventory> all = deps.findByJobId(j.id);
        long identified = all.stream().filter(d -> !"JDK".equals(d.dependencyType) && !"UNRESOLVED".equals(d.confidenceLevel)).count();
        long resolved = all.stream().filter(d -> !"JDK".equals(d.dependencyType) && isResolved(d)).count();
        long unresolved = all.stream().filter(d -> !"JDK".equals(d.dependencyType) && !isResolved(d)).count();
        int sz = clamp(size);
        int from = Math.min(Math.max(page, 0) * sz, all.size());
        int to = Math.min(from + sz, all.size());
        List<DependencyItem> items = all.subList(from, to).stream().map(d -> new DependencyItem(d.groupId, d.artifactId,
                d.version, d.dependencyType, d.identificationMethod, d.confidenceLevel, d.resolutionStatus, d.evidence)).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("identifiedDependencies", identified);
        out.put("resolvedDependencies", resolved);
        out.put("unresolvedDependencies", unresolved);
        out.put("page", Math.max(page, 0));
        out.put("size", sz);
        out.put("totalElements", all.size());
        out.put("dependencies", items);
        return out;
    }

    @GetMapping("/{jobId}/download")
    public ResponseEntity<Resource> download(@PathVariable String jobId, HttpServletRequest req) {
        String owner = owners.resolve(req);
        ReconstructionJob j = jobService.getForOwner(jobId, owner);
        if (j.jobStatus != JobStatus.COMPLETED && j.jobStatus != JobStatus.PARTIAL_SUCCESS)
            throw new ApiException(HttpStatus.CONFLICT, "NOT_READY", "Project is not available (status " + j.jobStatus + ")");
        Path zip = storage.resultZip(j.jobId);
        boolean expired = j.completedAt != null
                && j.completedAt.plus(Duration.ofHours(props.download().retentionHours())).isBefore(Instant.now());
        if (expired || !Files.isRegularFile(zip))
            throw new ApiException(HttpStatus.GONE, "DOWNLOAD_EXPIRED", "The download has expired and was removed");
        AUDIT.info("event=DOWNLOAD owner={} job={}", owner, j.jobId);
        audit.record(owner, j.jobId, "DOWNLOAD", null);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(j.jobId + "-reconstructed.zip").build().toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(new FileSystemResource(zip));
    }

    /** Dry run of a package/class rename (mapping file as JSON body). Nothing is written. */
    @PostMapping("/{jobId}/rename/preview")
    public Map<String, Object> renamePreview(@PathVariable String jobId, @RequestBody RenamePlanner.Mapping mapping, HttpServletRequest req)
            throws IOException {
        ReconstructionJob j = renameReady(jobId, req);
        try {
            return renamer.preview(j.jobId, mapping);
        } catch (java.nio.file.NoSuchFileException e) {
            throw new ApiException(HttpStatus.GONE, "DOWNLOAD_EXPIRED", "The result archive has expired and was removed");
        } catch (RenameService.TooLarge e) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "PROJECT_TOO_LARGE", e.getMessage());
        }
    }

    /** Applies the mapping to a copy of the project (renamed.zip). {@code verify=true} also rebuilds it with Maven (can take minutes). */
    @PostMapping("/{jobId}/rename")
    public Map<String, Object> rename(@PathVariable String jobId, @RequestBody RenamePlanner.Mapping mapping,
                                      @RequestParam(defaultValue = "false") boolean verify, HttpServletRequest req)
            throws IOException, InterruptedException {
        ReconstructionJob j = renameReady(jobId, req);
        try {
            Map<String, Object> out = renamer.apply(j.jobId, mapping, verify);
            if (Boolean.TRUE.equals(out.get("applied"))) {
                String owner = owners.resolve(req);
                AUDIT.info("event=RENAME owner={} job={}", owner, j.jobId);
                audit.record(owner, j.jobId, "RENAME", null);
            }
            return out;
        } catch (java.nio.file.NoSuchFileException e) {
            throw new ApiException(HttpStatus.GONE, "DOWNLOAD_EXPIRED", "The result archive has expired and was removed");
        } catch (RenameService.TooLarge e) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "PROJECT_TOO_LARGE", e.getMessage());
        }
    }

    @GetMapping("/{jobId}/rename/download")
    public ResponseEntity<Resource> renameDownload(@PathVariable String jobId, HttpServletRequest req) {
        ReconstructionJob j = renameReady(jobId, req);
        Path zip = renamer.renamedZip(j.jobId);
        if (!Files.isRegularFile(zip))
            throw new ApiException(HttpStatus.NOT_FOUND, "NO_RENAME", "No renamed project exists for this job yet");
        String owner = owners.resolve(req);
        audit.record(owner, j.jobId, "DOWNLOAD", "renamed");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(j.jobId + "-renamed.zip").build().toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(new FileSystemResource(zip));
    }

    private ReconstructionJob renameReady(String jobId, HttpServletRequest req) {
        ReconstructionJob j = jobService.getForOwner(jobId, owners.resolve(req));
        if (j.jobStatus != JobStatus.COMPLETED && j.jobStatus != JobStatus.PARTIAL_SUCCESS)
            throw new ApiException(HttpStatus.CONFLICT, "NOT_READY", "Project is not available (status " + j.jobStatus + ")");
        return j;
    }

    @PostMapping("/{jobId}/cancel")
    public Map<String, Object> cancel(@PathVariable String jobId, HttpServletRequest req) {
        String owner = owners.resolve(req);
        ReconstructionJob j = jobService.requestCancel(jobId, owner);
        AUDIT.info("event=CANCEL owner={} job={}", owner, j.jobId);
        audit.record(owner, j.jobId, "CANCEL", null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jobId", j.jobId);
        out.put("status", j.jobStatus.name());
        return out;
    }

    @GetMapping("/{jobId}/stages")
    public List<StageItem> stageHistory(@PathVariable String jobId, HttpServletRequest req) {
        ReconstructionJob j = jobService.getForOwner(jobId, owners.resolve(req));
        List<StageItem> out = new java.util.ArrayList<>();
        for (ProcessingStage s : stages.findByJobIdOrderByStartTimeAsc(j.id)) {
            Long ms = s.endTime == null ? null : Duration.between(s.startTime, s.endTime).toMillis();
            out.add(new StageItem(s.stageName, s.stageStatus, s.startTime, s.endTime, ms, s.attemptNumber, s.errorDetails));
        }
        return out;
    }

    /** One decompiled source file, read from the result archive. {@code path} is the class's generatedSourcePath, e.g. com/acme/Foo.java. */
    @GetMapping("/{jobId}/source")
    public ResponseEntity<String> source(@PathVariable String jobId, @RequestParam String path, HttpServletRequest req) throws IOException {
        ReconstructionJob j = jobService.getForOwner(jobId, owners.resolve(req));
        if (j.jobStatus != JobStatus.COMPLETED && j.jobStatus != JobStatus.PARTIAL_SUCCESS)
            throw new ApiException(HttpStatus.CONFLICT, "NOT_READY", "Sources are not available (status " + j.jobStatus + ")");
        if (!SourceReader.validPath(path))
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_PATH", "path must be a relative .java path such as com/acme/Foo.java");
        Path zip = storage.resultZip(j.jobId);
        if (!Files.isRegularFile(zip))
            throw new ApiException(HttpStatus.GONE, "DOWNLOAD_EXPIRED", "The result archive has expired and was removed");
        try {
            String text = sources.read(zip, path).orElseThrow(() ->
                    new ApiException(HttpStatus.NOT_FOUND, "SOURCE_NOT_FOUND", "No such source file in this job: " + path));
            return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/plain;charset=UTF-8")).body(text);
        } catch (SourceReader.TooLarge e) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "SOURCE_TOO_LARGE", e.getMessage());
        }
    }

    /**
     * The same class decompiled by a chosen engine (VINEFLOWER or CFR), for comparing with the shipped source. The class is decompiled on
     * demand from the job's workspace and cached there. Available while the workspace exists (same window as the download).
     */
    @GetMapping("/{jobId}/source/alternate")
    public EngineCompareService.Alternate alternate(@PathVariable String jobId, @RequestParam String path, @RequestParam String engine,
                                                    HttpServletRequest req) throws IOException {
        ReconstructionJob j = jobService.getForOwner(jobId, owners.resolve(req));
        if (j.jobStatus != JobStatus.COMPLETED && j.jobStatus != JobStatus.PARTIAL_SUCCESS)
            throw new ApiException(HttpStatus.CONFLICT, "NOT_READY", "Sources are not available (status " + j.jobStatus + ")");
        if (!SourceReader.validPath(path))
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_PATH", "path must be a relative .java path such as com/acme/Foo.java");
        if (!EngineCompareService.ENGINES.contains(engine == null ? "" : engine.toUpperCase(java.util.Locale.ROOT)))
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_ENGINE", "engine must be one of " + EngineCompareService.ENGINES);
        String host = path.substring(0, path.length() - ".java".length());
        if (classes.findFirstByJobIdAndClassName(j.id, host.replace('/', '.')).isEmpty())
            throw new ApiException(HttpStatus.NOT_FOUND, "SOURCE_NOT_FOUND", "No such class in this job: " + path);
        try {
            return compare.decompile(j.jobId, host, engine);
        } catch (java.nio.file.NoSuchFileException e) {
            throw new ApiException(HttpStatus.GONE, "WORKSPACE_REMOVED", "The job workspace was removed, so the class cannot be decompiled again");
        } catch (EngineCompareService.Unavailable e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ENGINE_UNAVAILABLE", e.getMessage());
        } catch (EngineCompareService.TooLarge e) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "SOURCE_TOO_LARGE", e.getMessage());
        }
    }

    /** Deletes a finished job: files first, then the database rows. The audit trail is kept. */
    @DeleteMapping("/{jobId}")
    public ResponseEntity<Void> delete(@PathVariable String jobId, HttpServletRequest req) throws IOException {
        String owner = owners.resolve(req);
        ReconstructionJob j = jobService.getForOwner(jobId, owner);
        if (!j.jobStatus.isTerminal()) throw new ApiException(HttpStatus.CONFLICT, "JOB_ACTIVE", "Cancel the job before deleting it");
        storage.deleteJob(j.jobId);
        jobService.deleteFinished(j);
        AUDIT.info("event=DELETE owner={} job={}", owner, j.jobId);
        audit.record(owner, j.jobId, "DELETE", "file=" + j.originalFilename);
        return ResponseEntity.noContent().build();
    }

    private JsonNode report(String jobId, HttpServletRequest req, String name) {
        ReconstructionJob j = jobService.getForOwner(jobId, owners.resolve(req));
        return reports.read(storage.reportsDir(j.jobId), name).orElseThrow(() ->
                new ApiException(HttpStatus.CONFLICT, "REPORT_NOT_READY", name + " is not available yet (status " + j.jobStatus + ")"));
    }

    private static boolean isResolved(DependencyInventory d) {
        return "RESOLVED".equals(d.resolutionStatus) || "BUNDLED".equals(d.resolutionStatus);
    }

    private static int clamp(int size) { return Math.min(Math.max(size, 1), 200); }
}
