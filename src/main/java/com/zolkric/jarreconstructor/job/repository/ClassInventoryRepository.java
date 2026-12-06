package com.zolkric.jarreconstructor.job.repository;

import com.zolkric.jarreconstructor.job.domain.ClassInventory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassInventoryRepository extends JpaRepository<ClassInventory, UUID> {
    Page<ClassInventory> findByJobId(UUID jobId, Pageable pageable);
    List<ClassInventory> findByJobId(UUID jobId);
    java.util.Optional<ClassInventory> findFirstByJobIdAndClassName(UUID jobId, String className);
    void deleteByJobId(UUID jobId);
}
