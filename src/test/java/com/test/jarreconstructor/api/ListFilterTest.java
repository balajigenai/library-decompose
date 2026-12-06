package com.test.jarreconstructor.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

import com.test.jarreconstructor.api.request.ListFilter;
import com.test.jarreconstructor.job.domain.JobStatus;

class ListFilterTest {
    @Test
    void emptyMeansAllStatuses() {
        assertEquals(JobStatus.values().length, ListFilter.statuses(null).size());
        assertEquals(JobStatus.values().length, ListFilter.statuses("  ").size());
        assertEquals(JobStatus.values().length, ListFilter.statuses(" , ").size());
    }

    @Test
    void parsesCommaSeparatedCaseInsensitive() {
        assertEquals(List.of(JobStatus.FAILED, JobStatus.PARTIAL_SUCCESS), ListFilter.statuses("failed, partial_success"));
    }

    @Test
    void unknownStatusIsRejected() {
        try { ListFilter.statuses("FAILED,BOGUS"); throw new AssertionError("expected exception"); }
        catch (IllegalArgumentException e) { assertTrue(e.getMessage().contains("BOGUS")); }
    }

    @Test
    void classStatusIsCaseInsensitiveAndEmptyMeansAll() {
        assertEquals("", ListFilter.classStatus(null));
        assertEquals("", ListFilter.classStatus("  "));
        assertEquals("FAILED", ListFilter.classStatus(" failed "));
        for (String s : List.of("SUCCESS", "PARTIAL", "FAILED", "MISSING")) assertEquals(s, ListFilter.classStatus(s));
    }

    @Test
    void unknownClassStatusIsRejected() {
        try { ListFilter.classStatus("BOGUS"); throw new AssertionError("expected exception"); }
        catch (IllegalArgumentException e) { assertTrue(e.getMessage().contains("BOGUS")); }
    }

    @Test
    void likePatternRemovesWildcards() {
        assertEquals("%acme%", ListFilter.likePattern(" ACME "));
        assertEquals("%ab%", ListFilter.likePattern("a%_b\\"));
        assertEquals("%", ListFilter.likePattern(null));
        assertEquals(102, ListFilter.likePattern("x".repeat(500)).length());
    }
}
