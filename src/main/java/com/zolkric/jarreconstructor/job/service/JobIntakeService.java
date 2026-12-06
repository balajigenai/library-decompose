package com.zolkric.jarreconstructor.job.service;

import com.zolkric.jarreconstructor.api.exception.ApiException;
import com.zolkric.jarreconstructor.api.request.JobOptions;
import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import com.zolkric.jarreconstructor.job.domain.JobStatus;
import com.zolkric.jarreconstructor.job.domain.ReconstructionJob;
import com.zolkric.jarreconstructor.job.repository.JobRepository;
import com.zolkric.jarreconstructor.security.ArchiveGuard;
import com.zolkric.jarreconstructor.storage.StorageService;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** Upload path: validate options, store the file, run archive security checks, then queue the job. */
@Service
public class JobIntakeService {
    private static final Set<String> STRATEGIES = Set.of("AUTO", "VINEFLOWER", "CFR");
    private static final List<JobStatus> ACTIVE = Arrays.stream(JobStatus.values()).filter(s -> !s.isTerminal()).toList();

    private final JobRepository jobs;
    private final StorageService storage;
    private final ArchiveGuard guard;
    private final JarReconProperties props;

    public JobIntakeService(JobRepository jobs, StorageService storage, ArchiveGuard guard, JarReconProperties props) {
        this.jobs = jobs; this.storage = storage; this.guard = guard; this.props = props;
    }

    public ReconstructionJob submit(String owner, String idempotencyKey, MultipartFile file, JobOptions o,
                                    String licenseBasis, String approvalReference) throws IOException {
        String strategy = o.decompilerStrategy() == null ? "AUTO" : o.decompilerStrategy().toUpperCase(Locale.ROOT);
        if (!STRATEGIES.contains(strategy))
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_STRATEGY", "decompilerStrategy must be one of " + STRATEGIES);
        if (o.buildTool() != null && !"MAVEN".equalsIgnoreCase(o.buildTool()))
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_BUILD_TOOL", "Only MAVEN is supported");
        if (props.attestationRequired() && (blank(licenseBasis) || blank(approvalReference)))
            throw new ApiException(HttpStatus.BAD_REQUEST, "ATTESTATION_REQUIRED",
                    "licenseBasis and approvalReference are required: confirm you are entitled to reconstruct this JAR");
        if (o.maxRepairClasses() < 0 || o.maxRepairClasses() > 500)
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REPAIR_LIMIT", "maxRepairClasses must be between 0 and 500");
        if (!blank(idempotencyKey)) {
            var existing = jobs.findByOwnerIdAndIdempotencyKey(owner, idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }
        String name = sanitize(file.getOriginalFilename());
        int quota = props.limits().maxActiveJobsPerOwner();
        if (quota > 0 && jobs.countByOwnerIdAndJobStatusIn(owner, ACTIVE) >= quota)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "QUOTA_EXCEEDED",
                    "You already have " + quota + " queued or running jobs; wait for one to finish or cancel it");

        String publicId = "JOB-" + jobs.nextPublicSeq();
        StorageService.Stored stored;
        try (InputStream in = file.getInputStream()) { stored = storage.storeInput(publicId, in); }
        try {
            guard.validate(stored.path());
        } catch (RuntimeException | IOException e) {
            storage.deleteJob(publicId);
            throw e;
        }

        ReconstructionJob j = new ReconstructionJob();
        j.id = UUID.randomUUID();
        j.jobId = publicId;
        j.ownerId = owner;
        j.idempotencyKey = blank(idempotencyKey) ? null : idempotencyKey;
        j.originalFilename = name;
        j.originalFilePath = stored.path().toString();
        j.fileChecksum = stored.sha256();
        j.fileSize = stored.size();
        j.jobStatus = JobStatus.QUEUED;
        j.currentStage = JobStatus.QUEUED.name();
        j.decompilerStrategy = strategy;
        j.buildTool = "MAVEN";
        j.validationEnabled = o.validationEnabled();
        j.fallbackEnabled = o.fallbackEnabled();
        j.includeNestedJars = o.includeNestedJars();
        j.repairEnabled = o.repair();
        j.maxRepairClasses = o.maxRepairClasses();
        j.licenseBasis = blank(licenseBasis) ? null : licenseBasis.trim();
        j.approvalReference = blank(approvalReference) ? null : approvalReference.trim();
        j.createdAt = Instant.now();
        try {
            return jobs.save(j);
        } catch (DataIntegrityViolationException dup) {
            storage.deleteJob(publicId);
            return jobs.findByOwnerIdAndIdempotencyKey(owner, idempotencyKey).orElseThrow(() -> dup);
        }
    }

    private static String sanitize(String raw) {
        String n = raw == null ? "upload.jar" : raw;
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1).replaceAll("[^A-Za-z0-9._-]", "_");
        if (!n.toLowerCase(Locale.ROOT).endsWith(".jar"))
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_A_JAR", "Only .jar files are accepted");
        return n.length() > 200 ? n.substring(n.length() - 200) : n;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
