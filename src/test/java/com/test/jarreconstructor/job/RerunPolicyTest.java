package com.test.jarreconstructor.job;

import static com.test.jarreconstructor.job.domain.JobStatus.*;
import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.test.jarreconstructor.job.domain.JobStatus;
import com.test.jarreconstructor.job.service.RerunPolicy;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RerunPolicyTest {
    private static final ObjectMapper M = new ObjectMapper();

    @Test void onlyPartialAndFailedJobsAreEligible() {
        assertTrue(RerunPolicy.eligible(PARTIAL_SUCCESS));
        assertTrue(RerunPolicy.eligible(FAILED));
        for (JobStatus s : new JobStatus[]{COMPLETED, CANCELLED, QUEUED, ANALYZING, DECOMPILING, EXTRACTING,
                RESOLVING_DEPENDENCIES, RECONSTRUCTING, VALIDATING, PACKAGING, CANCEL_REQUESTED})
            assertFalse(RerunPolicy.eligible(s), s.name());
    }

    @Test void snapshotReadsBuildStatusAndErrorCount() throws Exception {
        var validation = M.readTree("{\"buildStatus\":\"COMPILATION\",\"compilerErrors\":[{\"file\":\"A.java\"},{\"file\":\"B.java\"},{\"file\":\"C.java\"}]}");
        Map<String, Object> m = RerunPolicy.snapshot(PARTIAL_SUCCESS, validation, Instant.parse("2026-12-06T10:00:00Z"));
        assertEquals("PARTIAL_SUCCESS", m.get("status"));
        assertEquals("COMPILATION", m.get("buildStatus"));
        assertEquals(3, m.get("compilerErrors"));
        assertEquals("2026-12-06T10:00:00Z", m.get("recordedAt"));
    }

    @Test void snapshotWithoutReportHasNulls() {
        Map<String, Object> m = RerunPolicy.snapshot(FAILED, null, Instant.EPOCH);
        assertEquals("FAILED", m.get("status"));
        assertNull(m.get("buildStatus"));
        assertNull(m.get("compilerErrors"));
    }

    @Test void snapshotToleratesOddReports() throws Exception {
        Map<String, Object> m = RerunPolicy.snapshot(FAILED, M.readTree("{\"buildStatus\":null,\"compilerErrors\":\"x\"}"), Instant.EPOCH);
        assertNull(m.get("buildStatus"));
        assertNull(m.get("compilerErrors"));
    }

    @Test void emptyErrorListCountsAsZero() throws Exception {
        assertEquals(0, RerunPolicy.snapshot(PARTIAL_SUCCESS, M.readTree("{\"buildStatus\":\"SUCCESS\",\"compilerErrors\":[]}"), Instant.EPOCH).get("compilerErrors"));
    }
}
