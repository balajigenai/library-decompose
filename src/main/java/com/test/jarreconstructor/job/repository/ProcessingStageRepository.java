package com.test.jarreconstructor.job.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

import com.test.jarreconstructor.job.domain.ProcessingStage;

public interface ProcessingStageRepository extends JpaRepository<ProcessingStage, UUID> {
    List<ProcessingStage> findByJobIdOrderByStartTimeAsc(UUID jobId);
}
