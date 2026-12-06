package com.test.jarreconstructor.rename;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;

import com.test.jarreconstructor.storage.StorageService;
import com.test.jarreconstructor.validation.compiler.MavenCompiler;
import com.test.jarreconstructor.validation.reporting.ReportService;

/**
 * Applies a package/class rename mapping to a job's reconstructed project. The original result.zip is never modified: the preview only
 * reads it, and apply writes a separate renamed.zip next to it (plus mapping.json and plan.json). Local files only, no Git, no network.
 */
@Service
public class RenameService {
    static final long MAX_TOTAL_BYTES = 256L * 1024 * 1024;
    static final int MAX_ENTRIES = 50_000;

    public static final class TooLarge extends RuntimeException { public TooLarge(String m) { super(m); } }

    private final StorageService storage;
    private final MavenCompiler maven;
    private final ReportService reports;

    public RenameService(StorageService storage, MavenCompiler maven, ReportService reports) {
        this.storage = storage; this.maven = maven; this.reports = reports;
    }

    /** Mapping chosen at upload; applied by the worker when the job has finished. */
    public static final String PENDING_FILE = "rename-on-complete.json";
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(RenameService.class);
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    public Path pendingMapping(String jobId) { return storage.jobDir(jobId).resolve(PENDING_FILE); }

    /** The stored result of an apply (also the automatic one after a job), or null when no rename has been run. */
    public Map<String, Object> storedPlan(String jobId) throws IOException {
        Path f = storage.jobDir(jobId).resolve("rename").resolve("plan.json");
        if (!Files.isRegularFile(f)) return null;
        return JSON.readValue(f.toFile(), new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() {});
    }

    /**
     * Applies the mapping chosen at upload, if any, to the finished job. Never throws: a conflict or error is recorded in
     * rename/plan.json (shown in the Rename tab) and the job result stays as it is.
     */
    public void applyPendingAfterJob(String jobId) {
        Path f = pendingMapping(jobId);
        if (!Files.isRegularFile(f)) return;
        Path dir = storage.jobDir(jobId).resolve("rename");
        try {
            Map<String, Object> out = apply(jobId, JSON.readValue(f.toFile(), RenamePlanner.Mapping.class), false);
            out.put("auto", true);
            Files.createDirectories(dir);
            reports.write(dir, "plan.json", out);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            LOG.warn("Automatic rename for {} failed: {}", jobId, e.toString());
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", false); out.put("dryRun", false); out.put("applied", false); out.put("auto", true);
            out.put("conflicts", java.util.List.of("The rename chosen at upload could not be applied: " + e.getMessage()));
            out.put("warnings", java.util.List.of()); out.put("moves", java.util.List.of()); out.put("changes", java.util.List.of());
            out.put("movedFiles", 0); out.put("changedFiles", 0); out.put("replacements", 0);
            try { Files.createDirectories(dir); reports.write(dir, "plan.json", out); } catch (IOException ignored) { }
        }
    }

    public Path retraceFile(String jobId) { return storage.jobDir(jobId).resolve("rename").resolve("retrace.txt"); }

    public Path renamedZip(String jobId) { return storage.jobDir(jobId).resolve("rename").resolve("renamed.zip"); }

    /** Dry run: what would move, how many replacements per file, warnings and conflicts. Writes nothing. */
    public Map<String, Object> preview(String jobId, RenamePlanner.Mapping mapping) throws IOException {
        return describe(RenamePlanner.plan(read(storage.resultZip(jobId)), mapping), false);
    }

    /** Writes renamed.zip when the plan has no conflicts; optionally rebuilds the renamed project with Maven. */
    public Map<String, Object> apply(String jobId, RenamePlanner.Mapping mapping, boolean verify) throws IOException, InterruptedException {
        RenamePlanner.Plan plan = RenamePlanner.plan(read(storage.resultZip(jobId)), mapping);
        Map<String, Object> out = describe(plan, true);
        if (!plan.ok()) { out.put("applied", false); return out; }
        Path dir = storage.jobDir(jobId).resolve("rename");
        Files.createDirectories(dir);
        Path tmp = dir.resolve("renamed.zip.tmp");
        write(plan.files(), tmp);
        Files.move(tmp, renamedZip(jobId), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("packages", mapping.packages()); m.put("classes", mapping.classes());
        reports.write(dir, "mapping.json", m);
        Files.writeString(retraceFile(jobId), retraceText(jobId, plan), java.nio.charset.StandardCharsets.UTF_8);
        out.put("applied", true);
        out.put("files", plan.files().size());
        if (verify) out.put("verification", verify(dir, plan));
        reports.write(dir, "plan.json", out);
        return out;
    }

    /** ProGuard-style list "old.Fqn -> new.Fqn", for reading old stack traces and logs against the renamed project. */
    static String retraceText(String jobId, RenamePlanner.Plan plan) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Rename mapping for job ").append(jobId).append(": original name -> new name\n");
        for (String p : plan.packages()) sb.append("# package ").append(p).append('\n');
        for (String r : plan.retrace()) sb.append(r).append('\n');
        return sb.toString();
    }

    private Map<String, Object> verify(Path dir, RenamePlanner.Plan plan) throws IOException, InterruptedException {
        Path build = dir.resolve("build");
        com.test.jarreconstructor.common.Fs.deleteRecursively(build);
        String prefix = RenamePlanner.projectPrefix(plan.files().keySet());
        for (Map.Entry<String, byte[]> e : plan.files().entrySet()) {
            String rel = e.getKey().startsWith(prefix) ? e.getKey().substring(prefix.length()) : e.getKey();
            Path to = build.resolve(rel).normalize();
            if (!to.startsWith(build)) continue;
            Files.createDirectories(to.getParent());
            Files.write(to, e.getValue());
        }
        Map<String, Object> v = new LinkedHashMap<>();
        if (!Files.isRegularFile(build.resolve("pom.xml"))) { v.put("status", "NO_POM"); return v; }
        Path settings = maven.writeSettings(dir.resolve("maven-settings.xml"));
        MavenCompiler.Result r = maven.compile("rename-verify", build, null, settings, dir.resolve("maven-rename.log"), () -> false);
        v.put("status", r.kind() == MavenCompiler.Kind.SUCCESS ? "SUCCESS" : r.kind().name());
        v.put("errors", r.diagnostics() == null ? 0 : r.diagnostics().errors().size());
        v.put("note", "Built with the shipped pom.xml. A failure here may be a dependency problem that already existed before the rename; "
                + "compare with the original job's build status.");
        com.test.jarreconstructor.common.Fs.deleteRecursively(build);
        return v;
    }

    private static Map<String, Object> describe(RenamePlanner.Plan p, boolean applying) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", p.ok());
        m.put("dryRun", !applying);
        m.put("conflicts", p.conflicts());
        m.put("warnings", p.warnings());
        m.put("moves", p.moves());
        m.put("changes", p.changes());
        m.put("packagesAffected", p.packages());
        m.put("classesChanged", p.retrace().size());
        m.put("movedFiles", p.moves().size());
        m.put("changedFiles", p.changes().size());
        m.put("replacements", p.changes().stream().mapToInt(RenamePlanner.Change::replacements).sum());
        return m;
    }

    static Map<String, byte[]> read(Path zip) throws IOException {
        if (!Files.isRegularFile(zip)) throw new java.nio.file.NoSuchFileException(zip.toString());
        Map<String, byte[]> files = new TreeMap<>();
        long total = 0;
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            if (zf.size() > MAX_ENTRIES) throw new TooLarge("The project has more than " + MAX_ENTRIES + " files");
            for (var en = zf.entries(); en.hasMoreElements();) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) continue;
                String name = e.getName();
                if (name.startsWith("/") || name.contains("..") || name.contains("\\")) continue;
                try (InputStream in = zf.getInputStream(e)) {
                    byte[] data = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, MAX_TOTAL_BYTES - total + 1));
                    total += data.length;
                    if (total > MAX_TOTAL_BYTES) throw new TooLarge("The project is larger than " + MAX_TOTAL_BYTES / 1024 / 1024 + " MB");
                    files.put(name, data);
                }
            }
        }
        return files;
    }

    static void write(Map<String, byte[]> files, Path zip) throws IOException {
        try (OutputStream os = Files.newOutputStream(zip); ZipOutputStream zo = new ZipOutputStream(os)) {
            for (Map.Entry<String, byte[]> e : new TreeMap<>(files).entrySet()) {
                zo.putNextEntry(new ZipEntry(e.getKey()));
                zo.write(e.getValue());
                zo.closeEntry();
            }
        }
    }
}
