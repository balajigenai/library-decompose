package com.zolkric.jarreconstructor.validation.repair;

import com.zolkric.jarreconstructor.decompiler.cfr.CfrDecompiler;
import com.zolkric.jarreconstructor.decompiler.vineflower.VineflowerDecompiler;
import com.zolkric.jarreconstructor.decompiler.orchestrator.DecompilationOrchestrator;
import com.zolkric.jarreconstructor.reconstruction.project.ProjectPackager;
import com.zolkric.jarreconstructor.validation.compiler.MavenCompiler;
import com.zolkric.jarreconstructor.validation.diagnostics.CompilerDiagnosticsParser;
import com.zolkric.jarreconstructor.validation.diagnostics.SourceValidator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Component;

/**
 * Compile-driven repair. For classes whose compile errors look like decompiler mistakes (not missing libraries), the class is
 * decompiled again with the OTHER engine and the new source is kept only if it measurably helps:
 * fewer errors in that file and no more errors in all other files. Everything stays local: one decompiler JVM per engine and
 * at most two extra offline Maven builds.
 */
@Component
public class CompileRepairService {

    public record Request(Path project, Path baseBuildDir, Path work, Path logs, Path settings,
                          DecompilationOrchestrator.Input decompileInput, DecompilationOrchestrator.Output dec,
                          CompilerDiagnosticsParser.Result diag, int maxClasses, BooleanSupplier cancelled) {}

    /** {@code kind} and {@code diag} describe the build of the final source set; null when nothing was changed. */
    public record Outcome(DecompilationOrchestrator.Output dec, CompilerDiagnosticsParser.Result diag, MavenCompiler.Kind kind,
                          List<Map<String, Object>> details, int attempted, int accepted, Path buildDir) {
        public boolean changed() { return accepted > 0; }
    }

    private final DecompilationOrchestrator decompiler;
    private final MavenCompiler maven;
    private final ProjectPackager packager;

    public CompileRepairService(DecompilationOrchestrator decompiler, MavenCompiler maven, ProjectPackager packager) {
        this.decompiler = decompiler;
        this.maven = maven;
        this.packager = packager;
    }

    public Outcome repair(Request rq) throws IOException, InterruptedException {
        List<Map<String, Object>> details = new ArrayList<>();
        Map<String, DecompilationOrchestrator.ClassResult> byHost = new LinkedHashMap<>();
        for (DecompilationOrchestrator.ClassResult c : rq.dec().results()) byHost.put(c.hostClass(), c);

        // 1. candidates: files with only code errors, whose source came from a known engine
        List<String> candidates = new ArrayList<>();
        for (String f : CompilerDiagnosticsParser.codeErrorFiles(rq.diag())) {
            String host = f.endsWith(".java") ? f.substring(0, f.length() - 5) : f;
            DecompilationOrchestrator.ClassResult c = byHost.get(host);
            if (c != null && c.engine() != null) candidates.add(host);
            if (candidates.size() >= rq.maxClasses()) break;
        }
        if (candidates.isEmpty()) return new Outcome(rq.dec(), null, null, details, 0, 0, null);

        // 2. decompile each candidate with the engine that did NOT produce its current source
        Map<String, List<String>> perEngine = new TreeMap<>();
        for (String host : candidates) perEngine.computeIfAbsent(other(byHost.get(host).engine()), k -> new ArrayList<>()).add(host);
        Map<String, SourceValidator.Check> alt = new HashMap<>();
        Map<String, Path> altDir = new HashMap<>();
        for (Map.Entry<String, List<String>> e : perEngine.entrySet()) {
            Path out = rq.work().resolve("repair-" + e.getKey().toLowerCase(Locale.ROOT));
            Map<String, SourceValidator.Check> checks = decompiler.redecompile(e.getKey(), rq.decompileInput(), e.getValue(), out,
                    rq.logs().resolve("repair-decompile-" + e.getKey().toLowerCase(Locale.ROOT) + ".log"));
            for (String host : e.getValue()) { alt.put(host, checks.get(host)); altDir.put(host, out); }
        }
        List<String> usable = new ArrayList<>();
        for (String host : candidates) {
            SourceValidator.Check c = alt.get(host);
            if (c != null && SourceValidator.SUCCESS.equals(c.status())) usable.add(host);
            else details.add(detail(host, byHost.get(host).engine(), other(byHost.get(host).engine()), false,
                    "alternate engine output was " + (c == null ? "missing" : c.status())));
        }
        if (usable.isEmpty()) return new Outcome(rq.dec(), null, null, details, candidates.size(), 0, null);

        // 3. trial build with every usable alternate source swapped in
        Path trial = rq.work().resolve("build-repair");
        packager.copyForBuild(rq.baseBuildDir(), trial);
        for (String host : usable) swap(altDir.get(host), host, trial);
        MavenCompiler.Result tr = maven.compile("repair-trial", trial, null, rq.settings(), rq.logs().resolve("maven-repair.log"), rq.cancelled());
        if (tr.kind() != MavenCompiler.Kind.SUCCESS && tr.kind() != MavenCompiler.Kind.COMPILATION) {
            for (String h : usable) details.add(detail(h, byHost.get(h).engine(), other(byHost.get(h).engine()), false,
                    "repair build could not run: " + tr.kind()));
            return new Outcome(rq.dec(), null, null, details, candidates.size(), 0, null);
        }
        Set<String> accepted = RepairRules.accepted(files(usable), counts(rq.diag()), counts(tr.diagnostics()));
        for (String h : usable) {
            boolean ok = accepted.contains(h + ".java");
            details.add(detail(h, byHost.get(h).engine(), other(byHost.get(h).engine()), ok,
                    ok ? "errors " + counts(rq.diag()).getOrDefault(h + ".java", 0) + " -> " + counts(tr.diagnostics()).getOrDefault(h + ".java", 0)
                       : "no improvement, original source kept"));
        }
        if (accepted.isEmpty()) return new Outcome(rq.dec(), null, null, details, candidates.size(), 0, null);

        // 4. final source set: if some trial swaps were rejected the trial build is not the final build, so build once more
        MavenCompiler.Result fin = tr;
        Path finBuild = trial;
        if (accepted.size() != usable.size()) {
            Path last = rq.work().resolve("build-repair-final");
            packager.copyForBuild(rq.baseBuildDir(), last);
            for (String h : usable) if (accepted.contains(h + ".java")) swap(altDir.get(h), h, last);
            finBuild = last;
            fin = maven.compile("repair-final", last, null, rq.settings(), rq.logs().resolve("maven-repair-final.log"), rq.cancelled());
        }

        // 5. apply to the real project and to the result list
        Path srcDir = rq.decompileInput().sourceOut();
        List<DecompilationOrchestrator.ClassResult> results = new ArrayList<>();
        for (DecompilationOrchestrator.ClassResult c : rq.dec().results()) {
            if (accepted.contains(c.hostClass() + ".java")) {
                Path to = srcDir.resolve(c.hostClass() + ".java");
                Files.copy(altDir.get(c.hostClass()).resolve(c.hostClass() + ".java"), to, StandardCopyOption.REPLACE_EXISTING);
                List<String> issues = new ArrayList<>(c.issues());
                issues.add("re-decompiled with " + other(c.engine()) + " after compile errors (previous engine " + c.engine() + ")");
                results.add(new DecompilationOrchestrator.ClassResult(c.hostClass(), c.packageName(), c.simpleName(), SourceValidator.SUCCESS,
                        other(c.engine()), c.sourcePath(), c.classFiles(), c.majorVersion(), issues));
            } else results.add(c);
        }
        List<String> notes = new ArrayList<>(rq.dec().notes());
        notes.add("Compile-driven repair: " + accepted.size() + " of " + candidates.size() + " class(es) replaced with the other engine's output");
        DecompilationOrchestrator.Output o = rq.dec();
        return new Outcome(new DecompilationOrchestrator.Output(results, o.primaryEngine(), o.fallbackEngine(), o.fallbackAttempted(),
                o.fallbackImproved(), notes), fin.diagnostics(), fin.kind(), details, candidates.size(), accepted.size(), finBuild);
    }

    static String other(String engine) { return CfrDecompiler.NAME.equalsIgnoreCase(engine) ? VineflowerDecompiler.NAME : CfrDecompiler.NAME; }

    private static void swap(Path fromDir, String host, Path buildDir) throws IOException {
        Path to = buildDir.resolve("src/main/java").resolve(host + ".java");
        Files.createDirectories(to.getParent());
        Files.copy(fromDir.resolve(host + ".java"), to, StandardCopyOption.REPLACE_EXISTING);
    }

    private static Set<String> files(List<String> hosts) {
        Set<String> s = new TreeSet<>();
        for (String h : hosts) s.add(h + ".java");
        return s;
    }

    private static Map<String, Integer> counts(CompilerDiagnosticsParser.Result r) {
        Map<String, Integer> m = new HashMap<>();
        for (CompilerDiagnosticsParser.Diagnostic d : r.errors()) m.merge(d.file(), 1, Integer::sum);
        return m;
    }

    private static Map<String, Object> detail(String host, String from, String to, boolean accepted, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("class", host.replace('/', '.')); m.put("from", from); m.put("to", to); m.put("accepted", accepted); m.put("reason", reason);
        return m;
    }
}
