package com.test.jarreconstructor.validation;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.test.jarreconstructor.validation.reporting.JobReportBuilder;
import com.test.jarreconstructor.validation.reporting.JobReportBuilder.Inputs;
import com.test.jarreconstructor.validation.reporting.JobReportBuilder.Job;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JobReportBuilderTest {
    private static final ObjectMapper M = new ObjectMapper();
    private static final Instant AT = Instant.parse("2026-12-06T10:00:00Z");
    private static final Job JOB = new Job("JOB-1", "sample.jar", "PARTIAL_SUCCESS", "2026-12-06T09:00:00Z", "2026-12-06T09:30:00Z",
            "VINEFLOWER", null, "OWN_WORK", "APPR-7");

    private static Inputs full() throws Exception {
        return new Inputs(JOB,
                M.readTree("{\"originalFile\":\"sample.jar\",\"jarType\":\"PLAIN\",\"javaRelease\":17,\"classCount\":3,\"nestedJars\":[\"a.jar\"],\"multiRelease\":false,\"signed\":false}"),
                M.readTree("{\"primaryEngine\":\"VINEFLOWER\",\"fallbackEngine\":\"CFR\",\"classes\":3,\"success\":2,\"partial\":1,\"failed\":0,\"missing\":0,\"notes\":[\"n1\"]}"),
                M.readTree("{\"buildStatus\":\"COMPILATION\",\"shippedPom\":{\"result\":\"COMPILATION\",\"errorCount\":2},"
                        + "\"compilerErrors\":[{\"file\":\"A.java\",\"line\":4,\"message\":\"cannot find symbol\",\"hint\":\"add a dependency\"},{\"file\":\"B.java\",\"line\":9,\"message\":\"x\"}],"
                        + "\"repairs\":{\"attempted\":1,\"accepted\":1,\"classes\":[{\"class\":\"a.A\",\"from\":\"VINEFLOWER\",\"to\":\"CFR\",\"accepted\":true,\"reason\":\"errors 3 -> 0\"}]},"
                        + "\"fixes\":{\"attempted\":1,\"accepted\":1,\"files\":[{\"file\":\"B.java\",\"accepted\":true,\"reason\":\"errors 1 -> 0\","
                        + "\"changes\":[{\"rule\":\"typed-empty-list\",\"line\":9,\"before\":\"SECRET_BEFORE_CODE\",\"after\":\"SECRET_AFTER_CODE\"}]}]}}"),
                M.readTree("{\"available\":true,\"summary\":{\"averageScore\":0.97,\"identical\":2}}"),
                M.readTree("{\"dependencies\":[{\"groupId\":\"org.x\",\"artifactId\":\"lib\",\"version\":\"1.0\",\"type\":\"THIRD_PARTY\",\"confidence\":\"HIGH\",\"resolution\":\"RESOLVED\"}]}"),
                M.readTree("{\"warnings\":[\"w1\"]}"),
                M.readTree("{\"status\":\"FAILED\",\"buildStatus\":\"COMPILATION\",\"compilerErrors\":12,\"recordedAt\":\"2026-12-06T08:00:00Z\"}"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> r, String k) { return (Map<String, Object>) r.get(k); }

    @Test void allSectionsArePresent() throws Exception {
        Map<String, Object> r = JobReportBuilder.build(full(), AT);
        for (String k : List.of("job", "analysis", "decompilation", "validation", "similarity", "dependencies", "previousRun", "warnings"))
            assertTrue(r.containsKey(k), k);
        assertEquals(List.of(), r.get("missingSections"));
        assertEquals("JOB-1", section(r, "job").get("jobId"));
        assertEquals("APPR-7", section(r, "job").get("approvalReference"));
        assertEquals(2, section(r, "validation").get("compilerErrorCount"));
        assertEquals(1, section(r, "analysis").get("nestedJarCount"));
        assertEquals(1, section(r, "dependencies").get("total"));
        assertEquals(12, section(r, "previousRun").get("compilerErrors"));
    }

    @Test void missingReportsAreListedAndOmitted() throws Exception {
        Inputs f = full();
        Map<String, Object> r = JobReportBuilder.build(new Inputs(JOB, null, f.decompilation(), null, null, f.dependencies(), null, null), AT);
        assertEquals(List.of("analysis", "validation", "similarity"), r.get("missingSections"));
        assertFalse(r.containsKey("analysis"));
        assertFalse(r.containsKey("validation"));
        assertFalse(r.containsKey("previousRun"));
        assertFalse(r.containsKey("warnings"));
        assertTrue(r.containsKey("decompilation"));
    }

    @Test void errorsAreCappedAndTotalIsReported() throws Exception {
        StringBuilder sb = new StringBuilder("{\"buildStatus\":\"COMPILATION\",\"compilerErrors\":[");
        for (int i = 0; i < 350; i++) sb.append(i == 0 ? "" : ",").append("{\"file\":\"F").append(i).append(".java\",\"line\":1,\"message\":\"m\"}");
        sb.append("]}");
        Inputs f = full();
        Map<String, Object> v = section(JobReportBuilder.build(new Inputs(JOB, null, null, M.readTree(sb.toString()), null, null, null, null), AT), "validation");
        assertEquals(350, v.get("compilerErrorCount"));
        assertEquals(JobReportBuilder.MAX_ERRORS, v.get("compilerErrorsShown"));
        assertEquals(JobReportBuilder.MAX_ERRORS, ((List<?>) v.get("compilerErrors")).size());
    }

    @Test void sourceCodeIsNeverCopied() throws Exception {
        Map<String, Object> r = JobReportBuilder.build(full(), AT);
        String json = M.writeValueAsString(r);
        String html = JobReportBuilder.html(r);
        for (String s : List.of(json, html)) {
            assertFalse(s.contains("SECRET_BEFORE_CODE"));
            assertFalse(s.contains("SECRET_AFTER_CODE"));
        }
        assertTrue(json.contains("typed-empty-list"));
    }

    @Test void htmlIsEscapedAndSelfContained() throws Exception {
        Job evil = new Job("JOB-<1>", "<script>alert(1)</script>.jar", "FAILED", null, null, null, "boom & \"bang\"", null, null);
        Map<String, Object> r = JobReportBuilder.build(new Inputs(evil, null, null, null, null, null, null, null), AT);
        String html = JobReportBuilder.html(r);
        assertFalse(html.contains("<script>"));
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;.jar"));
        assertTrue(html.contains("boom &amp; &quot;bang&quot;"));
        assertFalse(html.contains("http://"));
        assertFalse(html.contains("https://"));
        assertFalse(html.contains("<link"));
        assertFalse(html.contains("<script"));
        assertTrue(html.startsWith("<!doctype html>"));
    }

    @Test void htmlShowsSectionsAndFixDetails() throws Exception {
        String html = JobReportBuilder.html(JobReportBuilder.build(full(), AT));
        for (String s : List.of("Build and validation", "cannot find symbol", "typed-empty-list", "org.x:lib:1.0", "Previous run", "w1", "Similarity to the original bytecode"))
            assertTrue(html.contains(s), s);
    }
}
