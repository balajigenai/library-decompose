package com.zolkric.jarreconstructor.job.repository;

import com.zolkric.jarreconstructor.job.domain.ProcessingStage;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessingStageRepository extends JpaRepository<ProcessingStage, UUID> {
    List<ProcessingStage> findByJobIdOrderByStartTimeAsc(UUID jobId);
}
