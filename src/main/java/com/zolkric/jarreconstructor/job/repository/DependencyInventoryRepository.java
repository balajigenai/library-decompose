package com.zolkric.jarreconstructor.job.repository;

import com.zolkric.jarreconstructor.job.domain.DependencyInventory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DependencyInventoryRepository extends JpaRepository<DependencyInventory, UUID> {
    List<DependencyInventory> findByJobId(UUID jobId);
    void deleteByJobId(UUID jobId);
}
