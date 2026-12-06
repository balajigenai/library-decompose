package com.zolkric.jarreconstructor.validation.repair;

import com.zolkric.jarreconstructor.decompiler.orchestrator.DecompilationOrchestrator;
import com.zolkric.jarreconstructor.reconstruction.project.ProjectPackager;
import com.zolkric.jarreconstructor.validation.compiler.MavenCompiler;
import com.zolkric.jarreconstructor.validation.diagnostics.CompilerDiagnosticsParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Component;

/**
 * Applies the small source rewrites of {@link SourceFixers} to files that still have code errors, then keeps only the rewrites that
 * measurably help (fewer errors in that file, nothing else worse), exactly like the engine swap in {@link CompileRepairService}.
 */
@Component
public class SourceFixService {

    public record Request(Path srcDir, Path baseBuildDir, Path work, Path logs, Path settings,
                          DecompilationOrchestrator.Output dec, CompilerDiagnosticsParser.Result diag, int maxFiles, BooleanSupplier cancelled) {}

    public record Outcome(DecompilationOrchestrator.Output dec, CompilerDiagnosticsParser.Result diag, MavenCompiler.Kind kind,
                          List<Map<String, Object>> details, int attempted, int accepted, Path buildDir) {
        public boolean changed() { return accepted > 0; }
    }

    private final MavenCompiler maven;
    private final ProjectPackager packager;

    public SourceFixService(MavenCompiler maven, ProjectPackager packager) { this.maven = maven; this.packager = packager; }

    public Outcome fix(Request rq) throws IOException, InterruptedException {
        List<Map<String, Object>> details = new ArrayList<>();
        Map<String, List<CompilerDiagnosticsParser.Diagnostic>> byFile = new LinkedHashMap<>();
        for (CompilerDiagnosticsParser.Diagnostic d : rq.diag().errors()) byFile.computeIfAbsent(d.file(), k -> new ArrayList<>()).add(d);

        // 1. candidate rewrites for files with code errors only
        Map<String, SourceFixers.Result> proposals = new TreeMap<>();
        for (String file : CompilerDiagnosticsParser.codeErrorFiles(rq.diag())) {
            if (proposals.size() >= rq.maxFiles()) break;
            Path p = rq.srcDir().resolve(file).normalize();
            if (!p.startsWith(rq.srcDir().normalize()) || !Files.isRegularFile(p)) continue;
            SourceFixers.Result r = SourceFixers.apply(Files.readString(p, StandardCharsets.UTF_8), byFile.get(file));
            if (r.changed()) proposals.put(file, r);
        }
        if (proposals.isEmpty()) return new Outcome(rq.dec(), null, null, details, 0, 0, null);

        // 2. trial build with every proposal applied
        Path trial = rq.work().resolve("build-fix");
        packager.copyForBuild(rq.baseBuildDir(), trial);
        write(trial, proposals.keySet(), proposals);
        MavenCompiler.Result tr = maven.compile("fix-trial", trial, null, rq.settings(), rq.logs().resolve("maven-fix.log"), rq.cancelled());
        if (tr.kind() != MavenCompiler.Kind.SUCCESS && tr.kind() != MavenCompiler.Kind.COMPILATION) {
            for (String f : proposals.keySet()) details.add(detail(f, proposals.get(f), false, "fix build could not run: " + tr.kind()));
            return new Outcome(rq.dec(), null, null, details, proposals.size(), 0, null);
        }
        Map<String, Integer> before = counts(rq.diag()), after = counts(tr.diagnostics());
        Set<String> accepted = RepairRules.accepted(proposals.keySet(), before, after);
        for (String f : proposals.keySet()) {
            boolean ok = accepted.contains(f);
            details.add(detail(f, proposals.get(f), ok, ok ? "errors " + before.getOrDefault(f, 0) + " -> " + after.getOrDefault(f, 0)
                    : "no improvement, original source kept"));
        }
        if (accepted.isEmpty()) return new Outcome(rq.dec(), null, null, details, proposals.size(), 0, null);

        // 3. final source set (a second build only when some rewrites were rejected)
        MavenCompiler.Result fin = tr;
        Path finBuild = trial;
        if (accepted.size() != proposals.size()) {
            Path last = rq.work().resolve("build-fix-final");
            packager.copyForBuild(rq.baseBuildDir(), last);
            write(last, accepted, proposals);
            finBuild = last;
            fin = maven.compile("fix-final", last, null, rq.settings(), rq.logs().resolve("maven-fix-final.log"), rq.cancelled());
        }

        // 4. apply to the real source tree and record on the class results
        List<DecompilationOrchestrator.ClassResult> results = new ArrayList<>();
        for (DecompilationOrchestrator.ClassResult c : rq.dec().results()) {
            String key = c.hostClass() + ".java";
            if (accepted.contains(key)) {
                Files.writeString(rq.srcDir().resolve(key), proposals.get(key).source(), StandardCharsets.UTF_8);
                List<String> issues = new ArrayList<>(c.issues());
                for (SourceFixers.Fix f : proposals.get(key).fixes()) issues.add("source fix (" + f.rule() + ") at line " + f.line());
                results.add(new DecompilationOrchestrator.ClassResult(c.hostClass(), c.packageName(), c.simpleName(), c.status(), c.engine(),
                        c.sourcePath(), c.classFiles(), c.majorVersion(), issues));
            } else results.add(c);
        }
        List<String> notes = new ArrayList<>(rq.dec().notes());
        notes.add("Source fixes: " + accepted.size() + " of " + proposals.size() + " rewritten file(s) kept");
        DecompilationOrchestrator.Output o = rq.dec();
        return new Outcome(new DecompilationOrchestrator.Output(results, o.primaryEngine(), o.fallbackEngine(), o.fallbackAttempted(),
                o.fallbackImproved(), notes), fin.diagnostics(), fin.kind(), details, proposals.size(), accepted.size(), finBuild);
    }

    private static void write(Path buildDir, Collection<String> files, Map<String, SourceFixers.Result> proposals) throws IOException {
        for (String f : files) {
            Path to = buildDir.resolve("src/main/java").resolve(f);
            Files.createDirectories(to.getParent());
            Files.writeString(to, proposals.get(f).source(), StandardCharsets.UTF_8);
        }
    }

    private static Map<String, Integer> counts(CompilerDiagnosticsParser.Result r) {
        Map<String, Integer> m = new HashMap<>();
        for (CompilerDiagnosticsParser.Diagnostic d : r.errors()) m.merge(d.file(), 1, Integer::sum);
        return m;
    }

    private static Map<String, Object> detail(String file, SourceFixers.Result r, boolean accepted, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("file", file); m.put("accepted", accepted); m.put("reason", reason);
        m.put("changes", r.fixes().stream().map(f -> Map.of("rule", f.rule(), "line", f.line(), "before", f.before(), "after", f.after())).toList());
        return m;
    }
}
