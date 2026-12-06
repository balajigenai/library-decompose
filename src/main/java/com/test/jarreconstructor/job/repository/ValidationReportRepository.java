package com.test.jarreconstructor.job.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

import com.test.jarreconstructor.job.domain.ValidationReport;

public interface ValidationReportRepository extends JpaRepository<ValidationReport, UUID> {
    void deleteByJobId(UUID jobId);
}
