package com.zolkric.jarreconstructor.job.repository;

import com.zolkric.jarreconstructor.job.domain.WorkerLease;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkerLeaseRepository extends JpaRepository<WorkerLease, UUID> {
    Optional<WorkerLease> findByJobId(UUID jobId);
    List<WorkerLease> findByLeaseExpiresAtBefore(Instant cutoff);
    void deleteByJobId(UUID jobId);
}
