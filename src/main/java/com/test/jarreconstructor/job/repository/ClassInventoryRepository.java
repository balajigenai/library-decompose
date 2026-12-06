package com.test.jarreconstructor.job.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.test.jarreconstructor.job.domain.ClassInventory;

public interface ClassInventoryRepository extends JpaRepository<ClassInventory, UUID> {
    Page<ClassInventory> findByJobId(UUID jobId, Pageable pageable);
    List<ClassInventory> findByJobId(UUID jobId);

    /** {@code status} is an upper-case status or "" for all; {@code q} is a lower-case LIKE pattern (never null). Ordered so paging is stable. */
    @Query("select c from ClassInventory c where c.jobId = :jobId and (:status = '' or c.decompilationStatus = :status) "
            + "and lower(c.className) like :q order by c.className")
    Page<ClassInventory> search(@Param("jobId") UUID jobId, @Param("status") String status, @Param("q") String q, Pageable pageable);
    java.util.Optional<ClassInventory> findFirstByJobIdAndClassName(UUID jobId, String className);
    void deleteByJobId(UUID jobId);
}
