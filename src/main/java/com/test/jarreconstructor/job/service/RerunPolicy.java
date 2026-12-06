package com.test.jarreconstructor.job.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.test.jarreconstructor.job.domain.JobStatus;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Rules for re-running a finished job. Plain code so it can be tested without Spring or a database. */
public final class RerunPolicy {
    private RerunPolicy() {}

    /** Only jobs that ended partially successful or failed have something to repair. */
    public static boolean eligible(JobStatus status) {
        return status == JobStatus.PARTIAL_SUCCESS || status == JobStatus.FAILED;
    }

    /** The outcome a re-run replaces. {@code validation} is the stored validation report, or null when there is none. */
    public static Map<String, Object> snapshot(JobStatus status, JsonNode validation, Instant at) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", status.name());
        m.put("buildStatus", validation != null && validation.hasNonNull("buildStatus") ? validation.get("buildStatus").asText() : null);
        JsonNode errors = validation == null ? null : validation.get("compilerErrors");
        m.put("compilerErrors", errors != null && errors.isArray() ? errors.size() : null);
        m.put("recordedAt", at.toString());
        return m;
    }
}
