package com.test.jarreconstructor.job.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

import com.test.jarreconstructor.job.domain.DependencyInventory;

public interface DependencyInventoryRepository extends JpaRepository<DependencyInventory, UUID> {
    List<DependencyInventory> findByJobId(UUID jobId);
    void deleteByJobId(UUID jobId);
}
