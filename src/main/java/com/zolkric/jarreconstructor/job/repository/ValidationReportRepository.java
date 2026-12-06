package com.zolkric.jarreconstructor.job.repository;

import com.zolkric.jarreconstructor.job.domain.ValidationReport;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationReportRepository extends JpaRepository<ValidationReport, UUID> {
    void deleteByJobId(UUID jobId);
}
