package com.zolkric.jarreconstructor.job.service;

import com.zolkric.jarreconstructor.api.exception.ApiException;
import com.zolkric.jarreconstructor.common.JobExceptions;
import com.zolkric.jarreconstructor.job.domain.JobStateMachine;
import com.zolkric.jarreconstructor.job.domain.JobStatus;
import com.zolkric.jarreconstructor.job.domain.ReconstructionJob;
import com.zolkric.jarreconstructor.job.repository.JobRepository;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobService {
    private final JobRepository jobs;

    public JobService(JobRepository jobs) { this.jobs = jobs; }

    @Transactional(readOnly = true)
    public ReconstructionJob get(UUID id) {
        return jobs.findById(id).orElseThrow(() -> new IllegalStateException("Job not found: " + id));
    }

    /** Another caller's job looks exactly like a missing job. */
    @Transactional(readOnly = true)
    public ReconstructionJob getForOwner(String publicId, String owner) {
        return jobs.findByJobId(publicId).filter(j -> j.ownerId.equals(owner))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "JOB_NOT_FOUND", "Job not found: " + publicId));
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ReconstructionJob> listForOwner(String owner, org.springframework.data.domain.Pageable pageable) {
        return jobs.findByOwnerIdOrderByCreatedAtDesc(owner, pageable);
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<ReconstructionJob> search(String owner, java.util.Collection<JobStatus> statuses, String likePattern,
                                                                          org.springframework.data.domain.Pageable pageable) {
        return jobs.search(owner, statuses, likePattern, pageable);
    }

    /** Removes the row (child rows cascade in the database). Only finished jobs can be deleted. Files are removed by the caller first. */
    @Transactional
    public void deleteFinished(ReconstructionJob j) {
        if (!j.jobStatus.isTerminal()) throw new ApiException(HttpStatus.CONFLICT, "JOB_ACTIVE", "Cancel the job before deleting it");
        jobs.deleteById(j.id);
    }

    @Transactional(readOnly = true)
    public boolean isCancelRequested(UUID id) { return jobs.findById(id).map(j -> j.cancelRequested).orElse(true); }

    /** Moves the job to the next stage, or aborts with Cancelled if a stop was requested. */
    @Transactional
    public void advance(UUID id, JobStatus status, int progress) {
        ReconstructionJob j = get(id);
        if (j.cancelRequested) throw new JobExceptions.Cancelled();
        if (j.jobStatus != status) JobStateMachine.require(j.jobStatus, status);
        j.jobStatus = status;
        j.currentStage = status.name();
        j.progressPercentage = progress;
        jobs.save(j);
    }

    @Transactional
    public void update(UUID id, Consumer<ReconstructionJob> change) {
        ReconstructionJob j = get(id);
        change.accept(j);
        jobs.save(j);
    }

    @Transactional
    public void finish(UUID id, JobStatus status, String error) {
        ReconstructionJob j = get(id);
        if (j.jobStatus.isTerminal()) return;
        JobStatus target = j.cancelRequested && status != JobStatus.FAILED ? JobStatus.CANCELLED : status;
        j.jobStatus = target;
        j.currentStage = target.name();
        j.completedAt = Instant.now();
        if (target == JobStatus.COMPLETED || target == JobStatus.PARTIAL_SUCCESS) j.progressPercentage = 100;
        if (error != null) j.errorMessage = error.length() > 4000 ? error.substring(0, 4000) : error;
        jobs.save(j);
    }

    @Transactional
    public ReconstructionJob requestCancel(String publicId, String owner) {
        ReconstructionJob j = getForOwner(publicId, owner);
        if (j.jobStatus.isTerminal()) throw new ApiException(HttpStatus.CONFLICT, "JOB_FINISHED", "Job already finished: " + j.jobStatus);
        j.cancelRequested = true;
        if (j.jobStatus == JobStatus.QUEUED) {
            j.jobStatus = JobStatus.CANCELLED;
            j.completedAt = Instant.now();
        } else {
            j.jobStatus = JobStatus.CANCEL_REQUESTED;
        }
        return jobs.save(j);
    }
}
