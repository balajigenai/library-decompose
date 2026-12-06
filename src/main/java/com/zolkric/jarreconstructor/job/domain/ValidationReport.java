package com.zolkric.jarreconstructor.job.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "validation_report")
public class ValidationReport {
    @Id public UUID id;
    public UUID jobId;
    public String buildStatus;
    public int totalSourceFiles;
    public int compiledSourceFiles;
    public int failedSourceFiles;
    @Column(columnDefinition = "text") public String reportPath;
    public Instant createdAt;
}
