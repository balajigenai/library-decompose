package com.zolkric.jarreconstructor.job;

import static com.zolkric.jarreconstructor.job.domain.JobStatus.*;
import static org.junit.jupiter.api.Assertions.*;

import com.zolkric.jarreconstructor.job.domain.JobStateMachine;
import org.junit.jupiter.api.Test;

class JobStateMachineTest {
    @Test void forwardOnly() {
        assertTrue(JobStateMachine.canTransition(QUEUED, ANALYZING));
        assertTrue(JobStateMachine.canTransition(ANALYZING, DECOMPILING));
        assertFalse(JobStateMachine.canTransition(VALIDATING, DECOMPILING));
    }

    @Test void terminalStatesAreFinal() {
        for (var t : new com.zolkric.jarreconstructor.job.domain.JobStatus[]{COMPLETED, PARTIAL_SUCCESS, FAILED, CANCELLED})
            assertFalse(JobStateMachine.canTransition(t, QUEUED));
    }

    @Test void completionOnlyFromPackaging() {
        assertTrue(JobStateMachine.canTransition(PACKAGING, COMPLETED));
        assertTrue(JobStateMachine.canTransition(PACKAGING, PARTIAL_SUCCESS));
        assertFalse(JobStateMachine.canTransition(VALIDATING, COMPLETED));
    }

    @Test void cancelAndFailFromAnywhereActive() {
        assertTrue(JobStateMachine.canTransition(DECOMPILING, CANCEL_REQUESTED));
        assertTrue(JobStateMachine.canTransition(CANCEL_REQUESTED, CANCELLED));
        assertTrue(JobStateMachine.canTransition(RECONSTRUCTING, FAILED));
    }
}
