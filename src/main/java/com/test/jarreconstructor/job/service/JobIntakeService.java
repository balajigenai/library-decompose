package com.test.jarreconstructor.job.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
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

import com.test.jarreconstructor.api.exception.ApiException;
import com.test.jarreconstructor.api.request.JobOptions;
import com.test.jarreconstructor.configuration.JarReconProperties;
import com.test.jarreconstructor.job.domain.JobStatus;
import com.test.jarreconstructor.job.domain.ReconstructionJob;
import com.test.jarreconstructor.job.repository.JobRepository;
import com.test.jarreconstructor.security.ArchiveGuard;
import com.test.jarreconstructor.storage.StorageService;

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
        return submit(owner, idempotencyKey, file, o, licenseBasis, approvalReference, null, null);
    }

    public ReconstructionJob submit(String owner, String idempotencyKey, MultipartFile file, JobOptions o,
                                    String licenseBasis, String approvalReference, MultipartFile renameMapping) throws IOException {
        return submit(owner, idempotencyKey, file, o, licenseBasis, approvalReference, renameMapping, null);
    }

    /**
     * {@code renameMapping}: optional JSON mapping file, applied automatically once the job has finished.
     * {@code parentPoms}: optional parent or BOM poms that help resolve dependency versions the embedded pom leaves open.
     */
    public ReconstructionJob submit(String owner, String idempotencyKey, MultipartFile file, JobOptions o,
                                    String licenseBasis, String approvalReference, MultipartFile renameMapping,
                                    List<MultipartFile> parentPoms) throws IOException {
        byte[] mappingJson = readMapping(renameMapping);
        List<byte[]> poms = readPoms(parentPoms);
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

        if (!poms.isEmpty()) {
            Path dir = storage.jobDir(publicId).resolve("supplied-poms");
            Files.createDirectories(dir);
            for (int i = 0; i < poms.size(); i++) Files.write(dir.resolve("pom-" + (i + 1) + ".xml"), poms.get(i));
        }
        if (mappingJson != null) {
            Path pending = storage.jobDir(publicId).resolve(com.test.jarreconstructor.rename.RenameService.PENDING_FILE);
            Files.createDirectories(pending.getParent());
            Files.write(pending, mappingJson);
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

    private static final long MAX_MAPPING_BYTES = 256 * 1024;
    private static final int MAX_PARENT_POMS = 10;
    private static final long MAX_PARENT_POM_BYTES = 2_000_000;

    /** Checks the optional parent/BOM poms before anything is stored. File names are never used as paths. */
    private static List<byte[]> readPoms(List<MultipartFile> files) throws IOException {
        if (files == null) return List.of();
        List<byte[]> out = new java.util.ArrayList<>();
        for (MultipartFile f : files) {
            if (f == null || f.isEmpty()) continue;
            if (out.size() >= MAX_PARENT_POMS)
                throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_PARENT_POM", "At most " + MAX_PARENT_POMS + " parent or BOM poms can be uploaded");
            if (f.getSize() > MAX_PARENT_POM_BYTES)
                throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_PARENT_POM", "Pom file #" + (out.size() + 1) + " is larger than 2 MB");
            byte[] raw = f.getBytes();
            if (com.test.jarreconstructor.reconstruction.pom.ManagedVersions.coordinatesOf(raw) == null)
                throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_PARENT_POM", "Pom file #" + (out.size() + 1)
                        + " is not a usable pom: it needs a <project> with artifactId, groupId and version (or a parent that gives them), written as plain values");
            out.add(raw);
        }
        return out;
    }

    /** Reads and checks the optional rename mapping before anything is stored; a bad mapping is a 400, not a failed job later. */
    private static byte[] readMapping(MultipartFile f) throws IOException {
        if (f == null || f.isEmpty()) return null;
        if (f.getSize() > MAX_MAPPING_BYTES)
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_RENAME_MAPPING", "The rename mapping file is larger than 256 KB");
        byte[] raw = f.getBytes();
        com.test.jarreconstructor.rename.RenamePlanner.Mapping m;
        try {
            m = new com.fasterxml.jackson.databind.ObjectMapper().readValue(raw, com.test.jarreconstructor.rename.RenamePlanner.Mapping.class);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_RENAME_MAPPING", "The rename mapping file is not valid JSON of the form {packages:[{from,to}], classes:[{from,to}]}");
        }
        java.util.List<String> problems = com.test.jarreconstructor.rename.RenamePlanner.check(m);
        if (!problems.isEmpty())
            throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_RENAME_MAPPING", "Rename mapping rejected: " + String.join("; ", problems));
        return raw;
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
