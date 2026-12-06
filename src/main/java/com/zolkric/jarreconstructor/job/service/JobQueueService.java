package com.zolkric.jarreconstructor.job.service;

import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import com.zolkric.jarreconstructor.job.domain.JobStatus;
import com.zolkric.jarreconstructor.job.domain.ReconstructionJob;
import com.zolkric.jarreconstructor.job.domain.WorkerLease;
import com.zolkric.jarreconstructor.job.repository.JobRepository;
import com.zolkric.jarreconstructor.job.repository.WorkerLeaseRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** PostgreSQL-backed queue: SKIP LOCKED claiming, time-limited leases, heartbeats, abandoned-job recovery. */
@Service
@ConditionalOnExpression("'${jarrecon.mode}' != 'api'")
public class JobQueueService {
    private static final Logger LOG = LoggerFactory.getLogger(JobQueueService.class);
    private final JobRepository jobs;
    private final WorkerLeaseRepository leases;
    private final JarReconProperties.Worker cfg;

    public JobQueueService(JobRepository jobs, WorkerLeaseRepository leases, JarReconProperties props) {
        this.jobs = jobs; this.leases = leases; this.cfg = props.worker();
    }

    @Transactional
    public Optional<UUID> claimNext(String workerId) {
        Optional<ReconstructionJob> next = jobs.lockNextQueued();
        if (next.isEmpty()) return Optional.empty();
        ReconstructionJob j = next.get();
        Instant now = Instant.now();
        j.jobStatus = JobStatus.ANALYZING;
        j.currentStage = JobStatus.ANALYZING.name();
        j.progressPercentage = 0;
        j.attemptCount += 1;
        if (j.startedAt == null) j.startedAt = now;
        jobs.save(j);

        WorkerLease l = leases.findByJobId(j.id).orElseGet(() -> {
            WorkerLease n = new WorkerLease();
            n.id = UUID.randomUUID();
            n.jobId = j.id;
            return n;
        });
        l.workerId = workerId;
        l.claimedAt = now;
        l.heartbeatAt = now;
        l.leaseExpiresAt = now.plusSeconds(cfg.leaseSeconds());
        leases.save(l);
        return Optional.of(j.id);
    }

    @Transactional
    public void heartbeat(UUID jobId, String workerId) {
        leases.findByJobId(jobId).filter(l -> l.workerId.equals(workerId)).ifPresent(l -> {
            Instant now = Instant.now();
            l.heartbeatAt = now;
            l.leaseExpiresAt = now.plusSeconds(cfg.leaseSeconds());
            leases.save(l);
        });
    }

    @Transactional
    public void release(UUID jobId) { leases.deleteByJobId(jobId); }

    /** Requeues (or fails) jobs whose worker stopped heartbeating. Never retries forever. */
    @Transactional
    public int recoverExpired() {
        int recovered = 0;
        for (WorkerLease l : leases.findByLeaseExpiresAtBefore(Instant.now())) {
            Optional<ReconstructionJob> job = jobs.findById(l.jobId);
            if (job.isPresent() && !job.get().jobStatus.isTerminal()) {
                ReconstructionJob j = job.get();
                if (j.cancelRequested) {
                    j.jobStatus = JobStatus.CANCELLED;
                    j.completedAt = Instant.now();
                } else if (j.attemptCount >= cfg.maxAttempts()) {
                    j.jobStatus = JobStatus.FAILED;
                    j.errorMessage = "Worker lost and maximum attempts (" + cfg.maxAttempts() + ") reached";
                    j.completedAt = Instant.now();
                } else {
                    j.jobStatus = JobStatus.QUEUED;
                    j.currentStage = JobStatus.QUEUED.name();
                }
                jobs.save(j);
                recovered++;
                LOG.warn("Recovered abandoned job {} -> {}", j.jobId, j.jobStatus);
            }
            leases.delete(l);
        }
        return recovered;
    }
}
