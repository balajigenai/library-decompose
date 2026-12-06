package com.test.jarreconstructor.api.response;

import java.time.Instant;

public record AuditItem(String event, String jobId, String detail, Instant at) {}
