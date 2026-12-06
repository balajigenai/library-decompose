package com.zolkric.jarreconstructor.api.response;

import java.time.Instant;

public record JobStatusResponse(String jobId, String status, String currentStage, int progress, int totalClasses,
                                int processedClasses, String decompilerEngine, String errorMessage,
                                Instant createdAt, Instant completedAt, String fileName) {}
