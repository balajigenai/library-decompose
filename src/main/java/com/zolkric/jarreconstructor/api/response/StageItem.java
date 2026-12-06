package com.zolkric.jarreconstructor.api.response;

import java.time.Instant;

public record StageItem(String stage, String status, Instant startTime, Instant endTime, Long durationMs, int attempt, String error) {}
