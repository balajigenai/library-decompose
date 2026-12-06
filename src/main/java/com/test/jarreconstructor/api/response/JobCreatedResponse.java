package com.test.jarreconstructor.api.response;

import java.time.Instant;

public record JobCreatedResponse(String jobId, String status, String fileName, Instant createdAt) {}
