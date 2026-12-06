package com.zolkric.jarreconstructor.job.domain;

public enum JobStatus {
    QUEUED, ANALYZING, DECOMPILING, EXTRACTING, RESOLVING_DEPENDENCIES, RECONSTRUCTING, VALIDATING, PACKAGING,
    COMPLETED, PARTIAL_SUCCESS, FAILED, CANCEL_REQUESTED, CANCELLED;

    public boolean isTerminal() { return this == COMPLETED || this == PARTIAL_SUCCESS || this == FAILED || this == CANCELLED; }
}
