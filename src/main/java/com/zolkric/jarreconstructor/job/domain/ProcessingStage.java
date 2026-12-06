package com.zolkric.jarreconstructor.job.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "processing_stage")
public class ProcessingStage {
    @Id public UUID id;
    public UUID jobId;
    public String stageName;
    public String stageStatus;
    public Instant startTime;
    public Instant endTime;
    public int attemptNumber;
    @Column(columnDefinition = "text") public String errorDetails;

    public static ProcessingStage running(UUID jobId, String stage, int attempt) {
        ProcessingStage s = new ProcessingStage();
        s.id = UUID.randomUUID();
        s.jobId = jobId;
        s.stageName = stage;
        s.stageStatus = "RUNNING";
        s.startTime = Instant.now();
        s.attemptNumber = attempt;
        return s;
    }
}
