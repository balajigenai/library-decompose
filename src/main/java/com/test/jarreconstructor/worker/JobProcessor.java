package com.test.jarreconstructor.worker;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.test.jarreconstructor.common.JobExceptions;
import com.test.jarreconstructor.configuration.JarReconProperties;
import com.test.jarreconstructor.job.domain.*;
import com.test.jarreconstructor.job.repository.*;
import com.test.jarreconstructor.job.service.JobService;
import com.test.jarreconstructor.pipeline.ReconstructionPipeline;
import com.test.jarreconstructor.rename.RenameService;
import com.test.jarreconstructor.storage.StorageService;

/** Runs one claimed job: wires the pure pipeline to persistence, stage records, cancellation and failure handling. */
@Component
@ConditionalOnExpression("'${jarrecon.mode}' != 'api'")
public class JobProcessor {
    private static final Logger LOG = LoggerFactory.getLogger(JobProcessor.class);

    private final JobService jobs;
    private final StorageService storage;
    private final ReconstructionPipeline pipeline;
    private final ClassInventoryRepository classRepo;
    private final DependencyInventoryRepository depRepo;
    private final ProcessingStageRepository stageRepo;
    private final ValidationReportRepository valRepo;
    private final TransactionTemplate tx;
    private final JarReconProperties props;
    private final RenameService renamer;

    public JobProcessor(JobService jobs, StorageService storage, ReconstructionPipeline pipeline, ClassInventoryRepository classRepo,
                        DependencyInventoryRepository depRepo, ProcessingStageRepository stageRepo, ValidationReportRepository valRepo,
                        TransactionTemplate tx, JarReconProperties props, RenameService renamer) {
        this.jobs = jobs; this.storage = storage; this.pipeline = pipeline; this.classRepo = classRepo; this.depRepo = depRepo;
        this.stageRepo = stageRepo; this.valRepo = valRepo; this.tx = tx; this.props = props; this.renamer = renamer;
    }

    public void process(UUID id) {
        ReconstructionJob job = jobs.get(id);
        String publicId = job.jobId;
        ProcessingStage[] current = new ProcessingStage[1];
        long[] lastCheck = {0};
        boolean[] cancelled = {false};
        int attempt = job.attemptCount;
        try {
            ReconstructionPipeline.Hooks hooks = new ReconstructionPipeline.Hooks() {
                @Override public void stage(JobStatus status, int progress) {
                    closeStage(current, "COMPLETED", null);
                    jobs.advance(id, status, progress);              // throws Cancelled if a stop was requested
                    current[0] = stageRepo.save(ProcessingStage.running(id, status.name(), attempt));
                }
                @Override public boolean cancelled() {
                    long now = System.currentTimeMillis();
                    if (!cancelled[0] && now - lastCheck[0] > 2000) {
                        lastCheck[0] = now;
                        cancelled[0] = jobs.isCancelRequested(id);
                    }
                    return cancelled[0];
                }
                @Override public void facts(String jarType, String javaVersion, int total, String engine) {
                    jobs.update(id, j -> {
                        if (jarType != null) j.jarType = jarType;
                        if (javaVersion != null) j.javaVersion = javaVersion;
                        if (total > 0) j.totalClasses = total;
                        if (engine != null) j.decompilerEngine = engine;
                    });
                }
                @Override public void processed(int n) { jobs.update(id, j -> j.processedClasses = n); }
            };
            ReconstructionPipeline.Options opt = new ReconstructionPipeline.Options(job.decompilerStrategy, job.validationEnabled,
                    job.fallbackEnabled, job.includeNestedJars, job.repairEnabled, job.maxRepairClasses);
            ReconstructionPipeline.Outcome out = pipeline.run(new ReconstructionPipeline.Request(publicId, storage.inputJar(publicId),
                    job.originalFilename, storage.jobDir(publicId), opt), hooks);
            closeStage(current, "COMPLETED", null);
            persist(id, out);
            if (out.status() == JobStatus.COMPLETED || out.status() == JobStatus.PARTIAL_SUCCESS) renamer.applyPendingAfterJob(publicId);
            jobs.finish(id, out.status(), out.message());
            LOG.info("Job {} finished: {}", publicId, out.status());
        } catch (JobExceptions.Cancelled e) {
            closeStage(current, "CANCELLED", null);
            jobs.finish(id, JobStatus.CANCELLED, null);
            LOG.info("Job {} cancelled", publicId);
        } catch (JobExceptions.Permanent e) {
            closeStage(current, "FAILED", e.getMessage());
            jobs.finish(id, JobStatus.FAILED, e.getMessage());
            LOG.warn("Job {} failed permanently: {}", publicId, e.getMessage());
        } catch (Exception e) {
            closeStage(current, "FAILED", String.valueOf(e));
            LOG.error("Job {} attempt {} failed", publicId, attempt, e);
            if (attempt < props.worker().maxAttempts() && !(e instanceof InterruptedException)) {
                jobs.update(id, j -> { j.jobStatus = JobStatus.QUEUED; j.currentStage = JobStatus.QUEUED.name(); j.errorMessage = "Attempt " + attempt + " failed: " + e; });
            } else {
                jobs.finish(id, JobStatus.FAILED, "Unexpected error: " + e);
            }
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
        }
    }

    private void closeStage(ProcessingStage[] holder, String status, String error) {
        ProcessingStage s = holder[0];
        if (s == null) return;
        s.stageStatus = status;
        s.endTime = Instant.now();
        s.errorDetails = error;
        stageRepo.save(s);
        holder[0] = null;
    }

    private void persist(UUID id, ReconstructionPipeline.Outcome out) {
        tx.executeWithoutResult(t -> {
            classRepo.deleteByJobId(id);
            depRepo.deleteByJobId(id);
            valRepo.deleteByJobId(id);
            List<ClassInventory> cls = new ArrayList<>(out.classes().size());
            for (ReconstructionPipeline.ClassOutcome c : out.classes()) {
                ClassInventory ci = new ClassInventory();
                ci.id = UUID.randomUUID(); ci.jobId = id; ci.className = c.className(); ci.packageName = c.packageName();
                ci.classFilePath = c.classFilePath(); ci.classVersion = c.classVersion(); ci.decompilationStatus = c.decompilationStatus();
                ci.selectedEngine = c.engine(); ci.generatedSourcePath = c.sourcePath(); ci.compilationStatus = c.compilationStatus();
                cls.add(ci);
            }
            classRepo.saveAll(cls);
            List<DependencyInventory> ds = new ArrayList<>(out.dependencies().size());
            out.dependencies().forEach(d -> {
                DependencyInventory di = new DependencyInventory();
                di.id = UUID.randomUUID(); di.jobId = id; di.groupId = d.groupId(); di.artifactId = d.artifactId(); di.version = d.version();
                di.dependencyType = d.type(); di.identificationMethod = d.method(); di.confidenceLevel = d.confidence();
                di.resolutionStatus = d.resolution(); di.evidence = d.evidence();
                ds.add(di);
            });
            depRepo.saveAll(ds);
            ValidationReport vr = new ValidationReport();
            vr.id = UUID.randomUUID(); vr.jobId = id; vr.buildStatus = out.buildStatus(); vr.totalSourceFiles = out.classes().size();
            vr.compiledSourceFiles = out.compiledFiles(); vr.failedSourceFiles = out.failedFiles(); vr.reportPath = "reports/validation.json";
            vr.createdAt = Instant.now();
            valRepo.save(vr);
        });
    }
}
