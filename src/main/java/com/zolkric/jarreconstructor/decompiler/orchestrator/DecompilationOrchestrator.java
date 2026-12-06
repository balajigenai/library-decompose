package com.zolkric.jarreconstructor.decompiler.orchestrator;

import com.zolkric.jarreconstructor.analysis.metadata.ClassMetadata;
import com.zolkric.jarreconstructor.common.JobExceptions;
import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import com.zolkric.jarreconstructor.decompiler.api.DecompilationRequest;
import com.zolkric.jarreconstructor.decompiler.api.DecompilationResult;
import com.zolkric.jarreconstructor.decompiler.api.DecompilerEngine;
import com.zolkric.jarreconstructor.decompiler.cfr.CfrDecompiler;
import com.zolkric.jarreconstructor.decompiler.vineflower.VineflowerDecompiler;
import com.zolkric.jarreconstructor.validation.diagnostics.SourceValidator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Component;

/**
 * Runs the primary engine over everything, validates each generated file, and re-runs ONLY the failed or partial
 * classes with the fallback engine. A fallback result replaces the primary result only when it is better.
 */
@Component
public class DecompilationOrchestrator {
    public record ClassResult(String hostClass, String packageName, String simpleName, String status, String engine,
                              String sourcePath, int classFiles, int majorVersion, List<String> issues) {}

    public record Input(Path classesDir, List<Path> libraries, List<ClassMetadata> classes, Path workDir, Path sourceOut,
                        Path logDir, String strategy, boolean fallbackEnabled, BooleanSupplier cancelled) {}

    public record Output(List<ClassResult> results, String primaryEngine, String fallbackEngine, int fallbackAttempted,
                         int fallbackImproved, List<String> notes) {
        public long count(String status) { return results.stream().filter(r -> r.status().equals(status)).count(); }
    }

    private final VineflowerDecompiler vineflower;
    private final CfrDecompiler cfr;
    private final SourceValidator validator;
    private final JarReconProperties.Decompiler cfg;

    public DecompilationOrchestrator(VineflowerDecompiler vineflower, CfrDecompiler cfr, SourceValidator validator,
                                     JarReconProperties props) {
        this.vineflower = vineflower;
        this.cfr = cfr;
        this.validator = validator;
        this.cfg = props.decompiler();
    }

    public Output run(Input in) throws IOException {
        List<String> notes = new ArrayList<>();
        DecompilerEngine primary = "CFR".equalsIgnoreCase(in.strategy()) ? cfr : vineflower;
        DecompilerEngine second = primary == cfr ? vineflower : cfr;
        DecompilationRequest probe = request(in, null, in.workDir(), in.logDir().resolve("probe.log"));
        if (!primary.supports(probe)) {
            notes.add(primary.getEngineName() + " is not available; using " + second.getEngineName() + " as primary");
            DecompilerEngine t = primary; primary = second; second = t;
        }
        if (!primary.supports(probe)) throw new JobExceptions.Permanent("No decompiler engine is available (Vineflower and CFR jars not found)");
        boolean fallback = in.fallbackEnabled() && second.supports(probe);
        if (in.fallbackEnabled() && !fallback) notes.add("Fallback engine " + second.getEngineName() + " is not available");

        // ---- group class files by host (top-level) class
        Map<String, List<ClassMetadata>> hosts = new TreeMap<>();
        for (ClassMetadata c : in.classes()) {
            if (c.parseFailed() && c.hostClass() == null) continue;
            if (c.internalName().endsWith("module-info")) { notes.add("module-info.class is not decompiled"); continue; }
            hosts.computeIfAbsent(c.hostClass(), k -> new ArrayList<>()).add(c);
        }

        // ---- primary run over everything
        Path primaryOut = in.workDir().resolve("decompiled-" + primary.getEngineName().toLowerCase(Locale.ROOT));
        Files.createDirectories(primaryOut);
        DecompilationResult pr = primary.decompile(request(in, null, primaryOut, in.logDir().resolve("decompile-" + primary.getEngineName().toLowerCase(Locale.ROOT) + ".log")));
        check(pr);
        if (pr.timedOut()) notes.add(primary.getEngineName() + " timed out; classes without output are treated as failed");
        else if (pr.exitCode() != 0) notes.add(primary.getEngineName() + " exited with code " + pr.exitCode() + (pr.error() != null ? " (" + pr.error() + ")" : ""));

        Map<String, SourceValidator.Check> checks = new HashMap<>();
        for (String host : hosts.keySet()) checks.put(host, validate(primaryOut, host));

        // ---- fallback only for what failed
        Map<String, SourceValidator.Check> fbChecks = new HashMap<>();
        Path fallbackOut = null;
        int attempted = 0, improved = 0;
        if (fallback) {
            List<String> bad = new ArrayList<>();
            for (String host : hosts.keySet()) if (!SourceValidator.SUCCESS.equals(checks.get(host).status())) bad.add(host);
            attempted = bad.size();
            if (!bad.isEmpty()) {
                fallbackOut = in.workDir().resolve("decompiled-" + second.getEngineName().toLowerCase(Locale.ROOT));
                Files.createDirectories(fallbackOut);
                List<String> files = new ArrayList<>();
                for (String h : bad) for (ClassMetadata c : hosts.get(h)) files.add(c.classFilePath());
                DecompilationResult fr = second.decompile(request(in, files, fallbackOut, in.logDir().resolve("decompile-" + second.getEngineName().toLowerCase(Locale.ROOT) + ".log")));
                check(fr);
                for (String h : bad) fbChecks.put(h, validate(fallbackOut, h));
            }
        }

        // ---- choose per class, copy into the source tree
        List<ClassResult> results = new ArrayList<>();
        for (Map.Entry<String, List<ClassMetadata>> e : hosts.entrySet()) {
            String host = e.getKey();
            SourceValidator.Check p = checks.get(host);
            SourceValidator.Check f = fbChecks.get(host);
            boolean useFallback = f != null && rank(f.status()) > rank(p.status());
            if (useFallback) improved++;
            SourceValidator.Check chosen = useFallback ? f : p;
            DecompilerEngine eng = useFallback ? second : primary;
            Path from = (useFallback ? fallbackOut : primaryOut).resolve(host + ".java");
            String rel = host + ".java";
            String engineName = SourceValidator.MISSING.equals(chosen.status()) ? null : eng.getEngineName();
            if (!SourceValidator.MISSING.equals(chosen.status()) && Files.isRegularFile(from)) {
                Path to = in.sourceOut().resolve(rel);
                Files.createDirectories(to.getParent());
                Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
            }
            List<String> issues = new ArrayList<>(chosen.issues());
            if (useFallback) issues.add("primary engine result was " + p.status() + ": " + String.join("; ", p.issues()));
            else if (f != null) issues.add("fallback " + second.getEngineName() + " was also unsuccessful (" + f.status() + ")");
            String simple = host.substring(host.lastIndexOf('/') + 1);
            String pkg = host.contains("/") ? host.substring(0, host.lastIndexOf('/')).replace('/', '.') : "";
            int major = e.getValue().stream().mapToInt(ClassMetadata::majorVersion).max().orElse(0);
            results.add(new ClassResult(host, pkg, simple, chosen.status(), engineName, rel, e.getValue().size(), major, issues));
        }
        List<String> dups = validator.findDuplicates(results.stream().map(ClassResult::sourcePath).toList());
        if (!dups.isEmpty()) notes.add("Case-insensitive file name collisions (break on Windows/macOS): " + dups);
        return new Output(results, primary.getEngineName(), fallback ? second.getEngineName() : null, attempted, improved, notes);
    }

    /** Re-runs one engine over selected top-level classes only. Used by the repair step; output goes to {@code outDir/<host>.java}. */
    public Map<String, SourceValidator.Check> redecompile(String engineName, Input in, Collection<String> hostClasses, Path outDir, Path log)
            throws IOException {
        DecompilerEngine eng = "CFR".equalsIgnoreCase(engineName) ? cfr : vineflower;
        Set<String> wanted = new HashSet<>(hostClasses);
        List<String> files = new ArrayList<>();
        for (ClassMetadata c : in.classes()) if (wanted.contains(c.hostClass())) files.add(c.classFilePath());
        Files.createDirectories(outDir);
        DecompilationResult r = eng.decompile(request(in, files, outDir, log));
        check(r);
        Map<String, SourceValidator.Check> out = new LinkedHashMap<>();
        for (String host : hostClasses) out.put(host, validate(outDir, host));
        return out;
    }

    public record Single(SourceValidator.Check check, Path file) {}

    /** True when the named engine can run on this node (its jar was found). */
    public boolean available(String engineName) {
        DecompilerEngine eng = "CFR".equalsIgnoreCase(engineName) ? cfr : vineflower;
        return eng.supports(new DecompilationRequest(Path.of("."), List.of(), null, Path.of("."), Path.of("."), Duration.ofMinutes(1), 64, () -> false));
    }

    /**
     * Decompiles one top-level class (and its inner classes, found next to it) with the named engine.
     * Used on demand to compare engines; the output goes to {@code outDir/<host>.java}.
     */
    public Single decompileOne(String engineName, Path classesDir, List<Path> libraries, String host, Path outDir, Path log,
                               BooleanSupplier cancelled) throws IOException {
        DecompilerEngine eng = "CFR".equalsIgnoreCase(engineName) ? cfr : vineflower;
        String hostFile = host + ".class";
        Path hostPath = classesDir.resolve(hostFile).normalize();
        if (!hostPath.startsWith(classesDir.normalize()) || !Files.isRegularFile(hostPath))
            throw new java.nio.file.NoSuchFileException(hostFile);
        List<String> files = new ArrayList<>();
        files.add(hostFile);
        String simple = hostPath.getFileName().toString();
        String prefix = simple.substring(0, simple.length() - 6) + "$";
        try (var s = Files.list(hostPath.getParent())) {
            for (Path p : (Iterable<Path>) s.sorted()::iterator) {
                String n = p.getFileName().toString();
                if (n.startsWith(prefix) && n.endsWith(".class")) files.add(classesDir.relativize(p).toString().replace('\\', '/'));
            }
        }
        Files.createDirectories(outDir);
        DecompilationRequest rq = new DecompilationRequest(classesDir, libraries, files, outDir, log, Duration.ofMinutes(cfg.timeoutMinutes()),
                cfg.memoryMb(), cancelled);
        if (!eng.supports(rq)) throw new IllegalStateException(eng.getEngineName() + " is not available on this node");
        DecompilationResult r = eng.decompile(rq);
        check(r);
        return new Single(validate(outDir, host), outDir.resolve(host + ".java"));
    }

    private SourceValidator.Check validate(Path outDir, String host) {
        String simple = host.substring(host.lastIndexOf('/') + 1);
        String pkg = host.contains("/") ? host.substring(0, host.lastIndexOf('/')).replace('/', '.') : "";
        return validator.check(outDir.resolve(host + ".java"), pkg, simple);
    }

    private static int rank(String s) {
        return switch (s) { case SourceValidator.SUCCESS -> 3; case SourceValidator.PARTIAL -> 2; case SourceValidator.FAILED -> 1; default -> 0; };
    }

    private static void check(DecompilationResult r) {
        if (r.cancelled()) throw new JobExceptions.Cancelled();
    }

    private DecompilationRequest request(Input in, List<String> files, Path out, Path log) {
        return new DecompilationRequest(in.classesDir(), in.libraries(), files, out, log,
                Duration.ofMinutes(cfg.timeoutMinutes()), cfg.memoryMb(), in.cancelled());
    }
}
