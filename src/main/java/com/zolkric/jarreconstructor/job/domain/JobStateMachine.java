package com.zolkric.jarreconstructor.job.domain;

import java.util.List;
import static com.zolkric.jarreconstructor.job.domain.JobStatus.*;

public final class JobStateMachine {
    private static final List<JobStatus> PIPELINE = List.of(QUEUED, ANALYZING, DECOMPILING, EXTRACTING,
            RESOLVING_DEPENDENCIES, RECONSTRUCTING, VALIDATING, PACKAGING);

    private JobStateMachine() {}

    public static boolean canTransition(JobStatus from, JobStatus to) {
        if (from.isTerminal() || from == to) return false;
        return switch (to) {
            case CANCEL_REQUESTED, CANCELLED, FAILED -> true;
            case QUEUED -> from != CANCEL_REQUESTED;
            case COMPLETED, PARTIAL_SUCCESS -> from == PACKAGING;
            default -> {
                int a = PIPELINE.indexOf(from);
                int b = PIPELINE.indexOf(to);
                yield a >= 0 && b > a;
            }
        };
    }

    public static void require(JobStatus from, JobStatus to) {
        if (!canTransition(from, to)) throw new IllegalStateException("Illegal job transition " + from + " -> " + to);
    }
}
