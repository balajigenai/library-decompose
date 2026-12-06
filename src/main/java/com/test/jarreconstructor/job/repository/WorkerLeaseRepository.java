package com.test.jarreconstructor.job.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

import com.test.jarreconstructor.job.domain.WorkerLease;

public interface WorkerLeaseRepository extends JpaRepository<WorkerLease, UUID> {
    Optional<WorkerLease> findByJobId(UUID jobId);
    List<WorkerLease> findByLeaseExpiresAtBefore(Instant cutoff);
    void deleteByJobId(UUID jobId);
}
