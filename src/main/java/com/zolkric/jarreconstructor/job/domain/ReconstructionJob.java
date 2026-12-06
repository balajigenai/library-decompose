package com.zolkric.jarreconstructor.job.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reconstruction_job")
public class ReconstructionJob {
    @Id public UUID id;
    public String jobId;
    public String ownerId;
    public String idempotencyKey;
    public String originalFilename;
    public String originalFilePath;
    public String fileChecksum;
    public long fileSize;
    public String jarType;
    public String javaVersion;
    public String decompilerEngine;
    @Enumerated(EnumType.STRING) public JobStatus jobStatus;
    public String currentStage;
    public int progressPercentage;
    public int totalClasses;
    public int processedClasses;
    public String decompilerStrategy;
    public String buildTool;
    public boolean validationEnabled;
    public boolean fallbackEnabled;
    public boolean includeNestedJars;
    public boolean repairEnabled = true;
    public int maxRepairClasses;
    public String licenseBasis;
    public String approvalReference;
    public int attemptCount;
    public boolean cancelRequested;
    public Instant createdAt;
    public Instant startedAt;
    public Instant completedAt;
    @Column(columnDefinition = "text") public String errorMessage;
}
