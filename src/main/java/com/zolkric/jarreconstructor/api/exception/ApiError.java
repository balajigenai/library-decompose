package com.zolkric.jarreconstructor.api.exception;

import java.time.Instant;

/** Standard error body for every failed request. */
public record ApiError(Instant timestamp, int status, String code, String message, String path) {}
