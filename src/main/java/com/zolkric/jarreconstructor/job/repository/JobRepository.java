package com.zolkric.jarreconstructor.job.repository;

import com.zolkric.jarreconstructor.job.domain.ReconstructionJob;
import com.zolkric.jarreconstructor.job.domain.JobStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobRepository extends JpaRepository<ReconstructionJob, UUID> {
    Optional<ReconstructionJob> findByJobId(String jobId);
    Page<ReconstructionJob> findByOwnerIdOrderByCreatedAtDesc(String ownerId, Pageable pageable);
    Optional<ReconstructionJob> findByOwnerIdAndIdempotencyKey(String ownerId, String idempotencyKey);
    long countByOwnerIdAndJobStatusIn(String ownerId, Collection<JobStatus> statuses);

    /** {@code q} is a lower-case LIKE pattern (never null) and {@code statuses} is never empty. */
    @Query("select j from ReconstructionJob j where j.ownerId = :owner and j.jobStatus in :statuses "
            + "and (lower(j.originalFilename) like :q or lower(j.jobId) like :q) order by j.createdAt desc")
    Page<ReconstructionJob> search(@Param("owner") String owner, @Param("statuses") Collection<JobStatus> statuses,
                                   @Param("q") String q, Pageable pageable);

    List<ReconstructionJob> findByCompletedAtBefore(Instant cutoff);

    /** PostgreSQL job queue: concurrent workers never receive the same row. */
    @Query(value = "SELECT * FROM reconstruction_job WHERE job_status = 'QUEUED' ORDER BY created_at LIMIT 1 FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    Optional<ReconstructionJob> lockNextQueued();

    @Query(value = "SELECT nextval('job_public_seq')", nativeQuery = true)
    long nextPublicSeq();
}
