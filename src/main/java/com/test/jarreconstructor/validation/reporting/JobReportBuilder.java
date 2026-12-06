package com.test.jarreconstructor.validation.reporting;

import com.fasterxml.jackson.databind.JsonNode;
import com.test.jarreconstructor.common.Json;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds the single per-job report (JSON structure and HTML page) from results that are already stored.
 * Plain code: no Spring, no file system, no network. The report never carries decompiled source code.
 */
public final class JobReportBuilder {
    public static final int MAX_ERRORS = 200;

    private JobReportBuilder() {}

    public record Job(String jobId, String fileName, String status, String createdAt, String completedAt, String decompilerEngine,
                      String errorMessage, String licenseBasis, String approvalReference) {}

    /** Any report node may be null when that report is not stored. */
    public record Inputs(Job job, JsonNode analysis, JsonNode decompilation, JsonNode validation, JsonNode equivalence,
                         JsonNode dependencies, JsonNode summary, JsonNode previousRun) {}

    public static Map<String, Object> build(Inputs in, Instant generatedAt) {
        Map<String, Object> r = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        r.put("generatedAt", generatedAt.toString());
        r.put("note", "Built from stored results only. It contains no decompiled source code.");
        r.put("job", job(in.job()));
        if (in.analysis() != null) r.put("analysis", analysis(in.analysis())); else missing.add("analysis");
        if (in.decompilation() != null) r.put("decompilation", decompilation(in.decompilation())); else missing.add("decompilation");
        if (in.validation() != null) r.put("validation", validation(in.validation())); else missing.add("validation");
        if (in.equivalence() != null) r.put("similarity", similarity(in.equivalence())); else missing.add("similarity");
        if (in.dependencies() != null) r.put("dependencies", dependencies(in.dependencies())); else missing.add("dependencies");
        if (in.previousRun() != null) r.put("previousRun", Json.MAPPER.convertValue(in.previousRun(), Object.class));
        List<String> warnings = strings(in.summary(), "warnings");
        if (!warnings.isEmpty()) r.put("warnings", warnings);
        r.put("missingSections", missing);
        return r;
    }

    // ------------------------------------------------------------------ sections

    private static Map<String, Object> job(Job j) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("jobId", j.jobId()); m.put("fileName", j.fileName()); m.put("status", j.status());
        m.put("createdAt", j.createdAt()); m.put("completedAt", j.completedAt()); m.put("decompilerEngine", j.decompilerEngine());
        m.put("errorMessage", j.errorMessage()); m.put("licenseBasis", j.licenseBasis()); m.put("approvalReference", j.approvalReference());
        return m;
    }

    private static Map<String, Object> analysis(JsonNode a) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String k : List.of("originalFile", "jarType", "javaRelease", "maxClassMajorVersion", "classCount", "multiRelease", "signed",
                "springBootVersion", "mainClass")) put(m, k, a.get(k));
        JsonNode nested = a.get("nestedJars");
        m.put("nestedJarCount", nested != null && nested.isArray() ? nested.size() : null);
        return m;
    }

    private static Map<String, Object> decompilation(JsonNode d) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String k : List.of("primaryEngine", "fallbackEngine", "classes", "success", "partial", "failed", "missing",
                "fallbackAttempted", "fallbackImproved")) put(m, k, d.get(k));
        m.put("notes", strings(d, "notes"));
        return m;
    }

    private static Map<String, Object> validation(JsonNode v) {
        Map<String, Object> m = new LinkedHashMap<>();
        put(m, "buildStatus", v.get("buildStatus"));
        put(m, "interpretation", v.get("interpretation"));
        JsonNode shipped = v.get("shippedPom");
        if (shipped != null) { m.put("shippedPomResult", text(shipped, "result")); put(m, "shippedPomErrors", shipped.get("errorCount")); }
        JsonNode vp = v.get("validationPom");
        if (vp != null) m.put("validationPomResult", text(vp, "result"));
        JsonNode errs = v.get("compilerErrors");
        int total = errs != null && errs.isArray() ? errs.size() : 0;
        List<Map<String, Object>> shown = new ArrayList<>();
        for (int i = 0; i < Math.min(total, MAX_ERRORS); i++) {
            JsonNode e = errs.get(i);
            Map<String, Object> row = new LinkedHashMap<>();
            put(row, "file", e.get("file")); put(row, "line", e.get("line")); put(row, "message", e.get("message")); put(row, "hint", e.get("hint"));
            shown.add(row);
        }
        m.put("compilerErrorCount", total);
        m.put("compilerErrorsShown", shown.size());
        m.put("compilerErrors", shown);
        JsonNode rep = v.get("repairs");
        if (rep != null) {
            Map<String, Object> r = new LinkedHashMap<>();
            put(r, "attempted", rep.get("attempted")); put(r, "accepted", rep.get("accepted"));
            List<Map<String, Object>> rows = new ArrayList<>();
            for (JsonNode c : iter(rep.get("classes"))) {
                Map<String, Object> row = new LinkedHashMap<>();
                put(row, "class", c.get("class")); put(row, "from", c.get("from")); put(row, "to", c.get("to"));
                put(row, "accepted", c.get("accepted")); put(row, "reason", c.get("reason"));
                rows.add(row);
            }
            r.put("classes", rows);
            m.put("repairs", r);
        }
        JsonNode fix = v.get("fixes");
        if (fix != null) {
            Map<String, Object> f = new LinkedHashMap<>();
            put(f, "attempted", fix.get("attempted")); put(f, "accepted", fix.get("accepted"));
            List<Map<String, Object>> rows = new ArrayList<>();
            for (JsonNode c : iter(fix.get("files"))) {
                Map<String, Object> row = new LinkedHashMap<>();
                put(row, "file", c.get("file")); put(row, "accepted", c.get("accepted")); put(row, "reason", c.get("reason"));
                List<Map<String, Object>> changes = new ArrayList<>();
                for (JsonNode ch : iter(c.get("changes"))) {          // rule and line only: the code before and after is not copied
                    Map<String, Object> cm = new LinkedHashMap<>();
                    put(cm, "rule", ch.get("rule")); put(cm, "line", ch.get("line"));
                    changes.add(cm);
                }
                row.put("changes", changes);
                rows.add(row);
            }
            f.put("files", rows);
            m.put("fixes", f);
        }
        return m;
    }

    private static Map<String, Object> similarity(JsonNode e) {
        Map<String, Object> m = new LinkedHashMap<>();
        boolean available = e.path("available").asBoolean(false);
        m.put("available", available);
        if (available && e.get("summary") != null) m.put("summary", Json.MAPPER.convertValue(e.get("summary"), Object.class));
        else put(m, "reason", e.get("reason"));
        return m;
    }

    private static Map<String, Object> dependencies(JsonNode d) {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Integer> byResolution = new LinkedHashMap<>();
        for (JsonNode x : iter(d.get("dependencies"))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("coordinate", text(x, "groupId") + ":" + text(x, "artifactId") + ":" + text(x, "version"));
            put(row, "type", x.get("type")); put(row, "confidence", x.get("confidence")); put(row, "resolution", x.get("resolution"));
            rows.add(row);
            byResolution.merge(String.valueOf(text(x, "resolution")), 1, Integer::sum);
        }
        m.put("total", rows.size());
        m.put("byResolution", byResolution);
        m.put("items", rows);
        return m;
    }

    // ------------------------------------------------------------------ HTML

    private static final Map<String, String> TITLES = Map.ofEntries(Map.entry("job", "Job"), Map.entry("analysis", "Analysis"),
            Map.entry("decompilation", "Decompilation"), Map.entry("validation", "Build and validation"),
            Map.entry("similarity", "Similarity to the original bytecode"), Map.entry("dependencies", "Dependencies"),
            Map.entry("previousRun", "Previous run"), Map.entry("warnings", "Warnings"), Map.entry("missingSections", "Not available"));

    public static String html(Map<String, Object> report) {
        StringBuilder b = new StringBuilder(8192);
        Map<String, Object> job = asMap(report.get("job"));
        String title = "Reconstruction report " + String.valueOf(job == null ? "" : job.get("jobId"));
        b.append("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
         .append("<title>").append(esc(title)).append("</title><style>")
         .append(":root{color-scheme:light dark;--bg:#fff;--fg:#1b1f24;--muted:#5b6672;--line:#d0d7de}")
         .append("@media(prefers-color-scheme:dark){:root{--bg:#0f1318;--fg:#e6edf3;--muted:#9aa7b4;--line:#2d3640}}")
         .append("body{margin:0;padding:24px 16px;background:var(--bg);color:var(--fg);font:15px/1.5 system-ui,sans-serif}")
         .append("main{max-width:960px;margin:0 auto}h1{font-size:1.5rem}h2{font-size:1.15rem;margin-top:1.6rem;border-bottom:1px solid var(--line)}")
         .append("table{border-collapse:collapse;width:100%;margin:.5rem 0;font-size:.9rem}th,td{border:1px solid var(--line);padding:4px 8px;text-align:left;vertical-align:top;overflow-wrap:anywhere}")
         .append("th{font-weight:600}thead th{white-space:nowrap}.muted{color:var(--muted)}ul{margin:.3rem 0;padding-left:1.2rem}")
         .append("</style></head><body><main>")
         .append("<h1>").append(esc(title)).append("</h1><p class=\"muted\">Generated ").append(esc(String.valueOf(report.get("generatedAt"))))
         .append(". ").append(esc(String.valueOf(report.get("note")))).append("</p>");
        for (Map.Entry<String, Object> e : report.entrySet()) {
            if (!TITLES.containsKey(e.getKey())) continue;
            Object v = e.getValue();
            if (v instanceof List<?> l && l.isEmpty()) continue;
            b.append("<h2>").append(esc(TITLES.get(e.getKey()))).append("</h2>");
            render(b, v, 0);
        }
        return b.append("</main></body></html>").toString();
    }

    private static void render(StringBuilder b, Object v, int depth) {
        if (v instanceof Map<?, ?> raw) {
            Map<String, Object> m = asMap(raw);
            b.append("<table><tbody>");
            for (Map.Entry<String, Object> e : m.entrySet()) {
                b.append("<tr><th scope=\"row\">").append(esc(label(e.getKey()))).append("</th><td>");
                renderCell(b, e.getValue(), depth + 1);
                b.append("</td></tr>");
            }
            b.append("</tbody></table>");
        } else if (v instanceof List<?> l) {
            renderList(b, l, depth);
        } else {
            b.append("<p>").append(esc(show(v))).append("</p>");
        }
    }

    private static void renderCell(StringBuilder b, Object v, int depth) {
        if (v instanceof Map<?, ?> || v instanceof List<?>) { if (depth < 5) render(b, v, depth); }
        else b.append(esc(show(v)));
    }

    private static void renderList(StringBuilder b, List<?> l, int depth) {
        if (l.isEmpty()) { b.append("<span class=\"muted\">none</span>"); return; }
        boolean rows = l.stream().allMatch(x -> x instanceof Map<?, ?>);
        if (!rows) {
            b.append("<ul>");
            for (Object x : l) b.append("<li>").append(esc(show(x))).append("</li>");
            b.append("</ul>");
            return;
        }
        Set<String> cols = new LinkedHashSet<>();
        for (Object x : l) cols.addAll(asMap(x).keySet());
        b.append("<table><thead><tr>");
        for (String c : cols) b.append("<th scope=\"col\">").append(esc(label(c))).append("</th>");
        b.append("</tr></thead><tbody>");
        for (Object x : l) {
            Map<String, Object> row = asMap(x);
            b.append("<tr>");
            for (String c : cols) { b.append("<td>"); renderCell(b, row.get(c), depth + 1); b.append("</td>"); }
            b.append("</tr>");
        }
        b.append("</tbody></table>");
    }

    // ------------------------------------------------------------------ helpers

    static String esc(String s) {
        StringBuilder o = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> o.append("&amp;");
                case '<' -> o.append("&lt;");
                case '>' -> o.append("&gt;");
                case '"' -> o.append("&quot;");
                case '\'' -> o.append("&#39;");
                default -> o.append(c);
            }
        }
        return o.toString();
    }

    private static String show(Object v) { return v == null ? "–" : String.valueOf(v); }

    private static String label(String key) {
        String s = key.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase();
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) { return o instanceof Map<?, ?> ? (Map<String, Object>) o : null; }

    private static Iterable<JsonNode> iter(JsonNode n) { return n != null && n.isArray() ? n : List.of(); }

    private static String text(JsonNode n, String field) {
        JsonNode v = n == null ? null : n.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }

    private static List<String> strings(JsonNode n, String field) {
        List<String> out = new ArrayList<>();
        JsonNode a = n == null ? null : n.get(field);
        if (a != null && a.isArray()) for (JsonNode x : a) out.add(x.asText());
        return out;
    }

    private static void put(Map<String, Object> m, String key, JsonNode v) {
        if (v == null || v.isNull()) m.put(key, null);
        else if (v.isNumber()) m.put(key, v.numberValue());
        else if (v.isBoolean()) m.put(key, v.asBoolean());
        else m.put(key, v.asText());
    }
}
