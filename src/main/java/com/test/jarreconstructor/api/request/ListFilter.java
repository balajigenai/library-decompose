package com.test.jarreconstructor.api.request;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import com.test.jarreconstructor.job.domain.JobStatus;

/** Parsing of the job list filters. Kept free of Spring so it can be tested directly. */
public final class ListFilter {
    private ListFilter() {}

    /** Comma-separated status names; empty or null means every status. Throws IllegalArgumentException for an unknown name. */
    public static List<JobStatus> statuses(String csv) {
        if (csv == null || csv.isBlank()) return Arrays.asList(JobStatus.values());
        List<JobStatus> out = new ArrayList<>();
        for (String part : csv.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            try { out.add(JobStatus.valueOf(p.toUpperCase(Locale.ROOT))); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException("Unknown status: " + p); }
        }
        return out.isEmpty() ? Arrays.asList(JobStatus.values()) : out;
    }

    private static final List<String> CLASS_STATUSES = List.of("SUCCESS", "PARTIAL", "FAILED", "MISSING");

    /** Decompilation status filter for the class list: upper-cased; empty or null means no filter ("").
     *  Throws IllegalArgumentException for an unsupported value. */
    public static String classStatus(String value) {
        if (value == null || value.isBlank()) return "";
        String v = value.trim().toUpperCase(Locale.ROOT);
        if (!CLASS_STATUSES.contains(v)) throw new IllegalArgumentException("Unknown status: " + value.trim());
        return v;
    }

    /** A lower-case LIKE pattern. LIKE wildcards typed by the user are removed so they cannot widen the search. */
    public static String likePattern(String q) {
        if (q == null) return "%";
        String t = q.trim().toLowerCase(Locale.ROOT).replace("%", "").replace("_", "").replace("\\", "");
        if (t.length() > 100) t = t.substring(0, 100);
        return "%" + t + "%";
    }
}
