package com.test.jarreconstructor.pipeline;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Component;

import com.test.jarreconstructor.analysis.bytecode.BytecodeAnalyzer;
import com.test.jarreconstructor.analysis.detection.JavaVersionDetector;
import com.test.jarreconstructor.analysis.detection.ObfuscationDetector;
import com.test.jarreconstructor.analysis.detection.PackageDetector;
import com.test.jarreconstructor.analysis.jar.ClassExtractor;
import com.test.jarreconstructor.analysis.jar.JarInspector;
import com.test.jarreconstructor.analysis.metadata.ClassMetadata;
import com.test.jarreconstructor.analysis.metadata.JarLayout;
import com.test.jarreconstructor.analysis.metadata.NestedJar;
import com.test.jarreconstructor.common.Fs;
import com.test.jarreconstructor.common.JobExceptions;
import com.test.jarreconstructor.common.JobLog;
import com.test.jarreconstructor.configuration.JarReconProperties;
import com.test.jarreconstructor.decompiler.orchestrator.DecompilationOrchestrator;
import com.test.jarreconstructor.dependency.analyzer.DependencyAnalyzer;
import com.test.jarreconstructor.dependency.model.DependencyRecord;
import com.test.jarreconstructor.dependency.model.DependencyReport;
import com.test.jarreconstructor.dependency.resolver.DependencyResolver;
import com.test.jarreconstructor.job.domain.JobStatus;
import com.test.jarreconstructor.reconstruction.pom.PomGenerator;
import com.test.jarreconstructor.reconstruction.pom.ManagedVersions;
import com.test.jarreconstructor.reconstruction.pom.StarterRules;
import com.test.jarreconstructor.reconstruction.pom.TidyPomGenerator;
import com.test.jarreconstructor.reconstruction.project.ProjectPackager;
import com.test.jarreconstructor.reconstruction.project.ReadmeGenerator;
import com.test.jarreconstructor.resource.extractor.ResourceExtractor;
import com.test.jarreconstructor.validation.compiler.MavenCompiler;
import com.test.jarreconstructor.validation.diagnostics.CompilerDiagnosticsParser;
import com.test.jarreconstructor.validation.diagnostics.DiagnosticHints;
import com.test.jarreconstructor.validation.diagnostics.SourceValidator;
import com.test.jarreconstructor.validation.equivalence.BytecodeEquivalence;
import com.test.jarreconstructor.validation.repair.CompileRepairService;
import com.test.jarreconstructor.validation.repair.SourceFixService;
import com.test.jarreconstructor.validation.reporting.ReportService;

/**
 * The whole reconstruction as plain code: no database, no HTTP. The job processor wires it to persistence;
 * tests call it directly.
 */
@Component
public class ReconstructionPipeline {

    public interface Hooks {
        void stage(JobStatus status, int progress);
        boolean cancelled();
        void facts(String jarType, String javaVersion, int totalClasses, String engine);
        void processed(int classes);
        static Hooks none() {
            return new Hooks() {
                public void stage(JobStatus s, int p) {}
                public boolean cancelled() { return false; }
                public void facts(String a, String b, int c, String d) {}
                public void processed(int n) {}
            };
        }
    }

    public record Options(String decompilerStrategy, boolean validationEnabled, boolean fallbackEnabled, boolean includeNestedJars,
                          boolean repair, int maxRepairClasses) {}

    public record Request(String jobId, Path jar, String originalName, Path jobDir, Options options) {}

    public record ClassOutcome(String className, String packageName, String classFilePath, int classVersion,
                               String decompilationStatus, String engine, String sourcePath, String compilationStatus) {}

    public record Outcome(JobStatus status, String message, List<ClassOutcome> classes, List<DependencyRecord> dependencies,
                          String buildStatus, int compiledFiles, int failedFiles, Path resultZip) {}

    private final JarReconProperties props;
    private final JarInspector inspector;
    private final ClassExtractor extractor;
    private final BytecodeAnalyzer bytecode;
    private final DecompilationOrchestrator decompiler;
    private final ResourceExtractor resources;
    private final DependencyAnalyzer dependencyAnalyzer;
    private final MavenCompiler maven;
    private final ProjectPackager packager;
    private final ReportService reports;
    private final CompileRepairService repairService;
    private final SourceFixService fixService;
    private final com.test.jarreconstructor.dependency.analyzer.KnownLibraries known;

    public ReconstructionPipeline(JarReconProperties props, JarInspector inspector, ClassExtractor extractor,
                                  BytecodeAnalyzer bytecode, DecompilationOrchestrator decompiler, ResourceExtractor resources,
                                  DependencyAnalyzer dependencyAnalyzer, MavenCompiler maven, ProjectPackager packager,
                                  ReportService reports, com.test.jarreconstructor.dependency.analyzer.KnownLibraries known,
                                  CompileRepairService repairService, SourceFixService fixService) {
        this.repairService = repairService;
        this.fixService = fixService;
        this.props = props; this.inspector = inspector; this.extractor = extractor; this.bytecode = bytecode;
        this.decompiler = decompiler; this.resources = resources; this.dependencyAnalyzer = dependencyAnalyzer;
        this.maven = maven; this.packager = packager; this.reports = reports; this.known = known;
    }

    public Outcome run(Request req, Hooks hooks) throws IOException, InterruptedException {
        BooleanSupplier cancelled = hooks::cancelled;
        Path work = req.jobDir().resolve("work");
        Path project = req.jobDir().resolve("project");
        Path reportsDir = project.resolve("reports");
        Path logs = req.jobDir().resolve("logs");
        Path classesDir = work.resolve("classes");
        Path nestedDir = work.resolve("nested");
        Fs.deleteRecursively(work);          // a retried attempt starts clean
        Fs.deleteRecursively(project);
        Files.createDirectories(work); Files.createDirectories(project); Files.createDirectories(reportsDir); Files.createDirectories(logs);
        JobLog log = new JobLog(logs.resolve("job.log"), req.jobId());
        List<String> warnings = new ArrayList<>();
        Options opt = req.options();

        // ============ ANALYZING
        hooks.stage(JobStatus.ANALYZING, 5);
        JarLayout layout = inspector.inspect(req.jar(), props.limits());
        warnings.addAll(layout.warnings());
        if (layout.multiRelease()) warnings.add("Multi-release JAR: only the base classes are decompiled; META-INF/versions variants are reported, not reconstructed.");
        ClassExtractor.Extraction ex = extractor.extract(req.jar(), layout, opt.includeNestedJars(), classesDir, nestedDir, props.limits());
        if (ex.classCount() == 0) throw new JobExceptions.InvalidArchive("The archive contains no application class files");
        List<ClassMetadata> classes = bytecode.analyze(classesDir);
        int maxMajor = JavaVersionDetector.maxMajor(classes);
        int release = JavaVersionDetector.release(maxMajor);
        String obf = ObfuscationDetector.detect(classes);
        if (obf != null) warnings.add(obf);
        long parseFailures = classes.stream().filter(ClassMetadata::parseFailed).count();
        if (parseFailures > 0) warnings.add(parseFailures + " class files could not be parsed by ASM");
        hooks.facts(layout.type().name(), "Java " + release, classes.size(), null);
        Map<String, Object> analysis = new LinkedHashMap<>();
        analysis.put("originalFile", req.originalName());
        analysis.put("jarType", layout.type());
        analysis.put("mainClass", layout.mainClass());
        analysis.put("startClass", layout.startClass());
        analysis.put("springBootVersion", layout.springBootVersion());
        analysis.put("multiRelease", layout.multiRelease());
        analysis.put("signed", layout.signed());
        analysis.put("entryCount", layout.entryCount());
        analysis.put("classCount", classes.size());
        analysis.put("nestedJars", ex.nestedJars().stream().map(NestedJar::entryName).toList());
        analysis.put("maxClassMajorVersion", maxMajor);
        analysis.put("javaRelease", release);
        analysis.put("classVersionHistogram", JavaVersionDetector.histogram(classes));
        analysis.put("packages", PackageDetector.classesPerPackage(classes));
        analysis.put("warnings", warnings);
        analysis.put("manifest", layout.manifest());
        reports.write(reportsDir, "analysis.json", analysis);
        log.info("ANALYZING", classes.size() + " classes, " + ex.nestedJars().size() + " nested jars, Java " + release);

        // ============ DECOMPILING
        hooks.stage(JobStatus.DECOMPILING, 15);
        List<Path> libs = new ArrayList<>();
        for (NestedJar n : ex.nestedJars()) libs.add(n.path());
        Path srcDir = project.resolve("src/main/java");
        Files.createDirectories(srcDir);
        DecompilationOrchestrator.Input decInput = new DecompilationOrchestrator.Input(classesDir, libs, classes, work, srcDir,
                logs, opt.decompilerStrategy(), opt.fallbackEnabled(), cancelled);
        DecompilationOrchestrator.Output dec = decompiler.run(decInput);
        hooks.facts(null, null, 0, dec.primaryEngine());
        hooks.processed(dec.results().size());
        warnings.addAll(dec.notes());
        writeDecompilationReport(reports, reportsDir, dec);
        log.info("DECOMPILING", "success=" + dec.count(SourceValidator.SUCCESS) + " partial=" + dec.count(SourceValidator.PARTIAL)
                + " failed=" + dec.count(SourceValidator.FAILED) + " missing=" + dec.count(SourceValidator.MISSING));

        // ============ EXTRACTING
        hooks.stage(JobStatus.EXTRACTING, 55);
        ResourceExtractor.Summary res = resources.extract(req.jar(), layout, project.resolve("src/main/resources"),
                reportsDir.resolve("original-metadata"), props.limits());
        warnings.addAll(res.notes());
        reports.write(reportsDir, "resources.json", res);

        // ============ RESOLVING_DEPENDENCIES
        hooks.stage(JobStatus.RESOLVING_DEPENDENCIES, 65);
        DependencyReport depReport = dependencyAnalyzer.analyze(new DependencyAnalyzer.Input(req.jar(), layout, classes,
                ex.nestedJars(), classesDir, logs.resolve("jdeps.log"), cancelled, req.jobDir().resolve("supplied-poms"), maven.repo()));
        List<DependencyRecord> analysed = depReport.dependencies();
        try {
            List<com.test.jarreconstructor.dependency.model.DependencyOverrides.Override> fixes =
                    com.test.jarreconstructor.dependency.model.DependencyOverrides.read(req.jobDir());
            if (!fixes.isEmpty()) {
                analysed = com.test.jarreconstructor.dependency.model.DependencyOverrides.apply(analysed, fixes);
                warnings.add(fixes.size() + " dependency corrections set by the job owner were applied");
            }
        } catch (IOException | RuntimeException e) {
            warnings.add("Saved dependency corrections could not be read and were ignored: " + e.getMessage());
        }
        List<DependencyRecord> deps = DependencyResolver.resolve(analysed, maven.repo());
        Map<String, Object> depJson = new LinkedHashMap<>();
        depJson.put("dependencies", deps);
        depJson.put("versionConflicts", depReport.versionConflicts());
        depJson.put("duplicateClasses", depReport.duplicateClasses());
        depJson.put("jdkModules", depReport.jdkModules());
        depJson.put("mainCoordinates", depReport.mainCoordinates());
        depJson.put("notes", depReport.notes());
        reports.write(reportsDir, "dependencies.json", depJson);
        warnings.addAll(depReport.notes().stream().filter(n -> !n.startsWith("Library fingerprint")).toList());

        // ============ RECONSTRUCTING
        hooks.stage(JobStatus.RECONSTRUCTING, 75);
        DependencyReport.EmbeddedCoordinates mc = depReport.mainCoordinates();
        PomGenerator.Coordinates coords = mc != null
                ? new PomGenerator.Coordinates(mc.groupId(), mc.artifactId(), mc.version() == null ? "1.0.0-RECONSTRUCTED" : mc.version())
                : new PomGenerator.Coordinates("reconstructed", PomGenerator.sanitizeArtifactId(req.originalName()), "1.0.0-RECONSTRUCTED");
        String compilerVer = props.validation().compilerPluginVersion();
        int pomRelease = JavaVersionDetector.pomRelease(maxMajor, Runtime.version().feature());
        if (pomRelease != release) warnings.add("Classes target Java " + release + " but the pom uses release " + pomRelease);
        PomGenerator.Boot boot = layout.springBoot() ? new PomGenerator.Boot(layout.springBootVersion(), layout.startClass()) : null;
        if (boot != null && boot.version() == null)
            warnings.add("Spring Boot application without a Spring-Boot-Version manifest entry: pom has no Boot parent; set one manually.");
        if (boot != null && boot.startClass() == null)
            warnings.add("No Start-Class in the manifest: the Boot plugin will search for the main class.");
        Files.writeString(project.resolve("pom.xml"), PomGenerator.shipped(coords, pomRelease, compilerVer, deps,
                "generated by java-jar-reconstruction-platform; dependencies with confidence below CONFIRMED must be verified", boot));
        // pom-tidy.xml: a shorter proposal beside the baseline pom.xml, for team verification. Never fails the job.
        try {
            ManagedVersions managedVersions = boot != null && boot.version() != null
                    ? ManagedVersions.load(maven.repo(), "org.springframework.boot", "spring-boot-starter-parent", boot.version())
                    : ManagedVersions.none("The application has no Spring Boot parent");
            TidyPomGenerator.Result tidy = TidyPomGenerator.generate(coords, pomRelease, compilerVer, boot, deps, managedVersions, StarterRules.defaults());
            Files.writeString(project.resolve(TidyPomGenerator.FILE), tidy.xml());
            reports.write(reportsDir, "tidy-pom.json", tidy.summary());
        } catch (IOException | RuntimeException e) {
            warnings.add("pom-tidy.xml could not be generated: " + e);
        }
        Files.createDirectories(project.resolve("src/main/resources"));

        // ============ VALIDATING
        hooks.stage(JobStatus.VALIDATING, 82);
        Map<String, String> compileStatus = new HashMap<>();
        String buildStatus = "SKIPPED";
        Map<String, Object> val = new LinkedHashMap<>();
        boolean r1Success = false;
        boolean anySource = dec.count(SourceValidator.SUCCESS) + dec.count(SourceValidator.PARTIAL) > 0;
        if (opt.validationEnabled() && anySource) {
            Path settings = maven.writeSettings(work.resolve("maven-settings.xml"));
            Path b1 = work.resolve("build-shipped");
            packager.copyForBuild(project, b1);
            MavenCompiler.Result r1 = maven.compile("shipped-pom", b1, null, settings, logs.resolve("maven-shipped.log"), cancelled);
            buildStatus = r1.kind().name();
            val.put("shippedPom", describe(r1));
            CompilerDiagnosticsParser.Result diag = r1.diagnostics();
            Path baseBuild = b1;
            MavenCompiler.Kind baseKind = r1.kind();
            boolean shippedPomUsed = true;
            if (r1.kind() == MavenCompiler.Kind.DEPENDENCY_RESOLUTION) {
                // second build separates dependency problems from decompilation problems
                Path b2 = work.resolve("build-validation");
                packager.copyForBuild(project, b2);
                Map<String, Path> nestedFiles = new LinkedHashMap<>();
                for (NestedJar n : ex.nestedJars()) nestedFiles.put(n.fileName(), n.path());
                Files.writeString(b2.resolve("pom.xml"), PomGenerator.validation(coords, pomRelease, compilerVer, deps, nestedFiles));
                MavenCompiler.Result r2 = maven.compile("validation-pom", b2, null, settings, logs.resolve("maven-validation.log"), cancelled);
                val.put("validationPom", describe(r2));
                if (r2.kind() == MavenCompiler.Kind.SUCCESS || r2.kind() == MavenCompiler.Kind.COMPILATION) {
                    diag = r2.diagnostics(); baseBuild = b2; baseKind = r2.kind(); shippedPomUsed = false;
                }
                val.put("interpretation", r2.kind() == MavenCompiler.Kind.SUCCESS
                        ? "Sources compile with the bundled/available libraries; the shipped pom still has dependency problems"
                        : r2.kind() == MavenCompiler.Kind.COMPILATION
                        ? "Dependencies were sufficient for the validation build, so remaining errors are compile errors in decompiled code"
                        : "Validation build could not run: " + r2.kind());
                if (r2.kind() == MavenCompiler.Kind.SUCCESS && r1.kind() == MavenCompiler.Kind.DEPENDENCY_RESOLUTION)
                    warnings.add("The shipped pom does not resolve in the approved repository; sources do compile against the bundled jars.");
            }
            Path rebuiltClasses = baseKind == MavenCompiler.Kind.SUCCESS ? baseBuild.resolve("target/classes") : null;
            Path currentBuild = baseBuild;
            MavenCompiler.Kind currentKind = baseKind;
            // ---- compile-driven repair: other engine for classes whose errors look like decompiler mistakes
            if (repairAllowed(opt) && baseKind == MavenCompiler.Kind.COMPILATION && diag.hasCompilerErrors()) {
                hooks.stage(JobStatus.VALIDATING, 88);
                CompileRepairService.Outcome ro = repairService.repair(new CompileRepairService.Request(project, baseBuild, work, logs, settings,
                        decInput, dec, diag, repairLimit(opt), cancelled));
                Map<String, Object> rep = new LinkedHashMap<>();
                rep.put("attempted", ro.attempted()); rep.put("accepted", ro.accepted()); rep.put("classes", ro.details());
                val.put("repairs", rep);
                if (ro.changed()) {
                    dec = ro.dec();
                    writeDecompilationReport(reports, reportsDir, dec);
                    diag = ro.diag();
                    rebuiltClasses = ro.kind() == MavenCompiler.Kind.SUCCESS && ro.buildDir() != null ? ro.buildDir().resolve("target/classes") : null;
                    currentBuild = ro.buildDir(); currentKind = ro.kind();
                    log.info("VALIDATING", "repair replaced " + ro.accepted() + " of " + ro.attempted() + " class(es)");
                    if (shippedPomUsed && ro.kind() == MavenCompiler.Kind.SUCCESS) { buildStatus = "SUCCESS"; r1Success = true; }
                    else if (!shippedPomUsed && ro.kind() == MavenCompiler.Kind.SUCCESS)
                        val.put("interpretation", "After repair the sources compile with the bundled/available libraries; the shipped pom still has dependency problems");
                } else log.info("VALIDATING", "repair attempted for " + ro.attempted() + " class(es); no replacement was better");
            }
            // ---- source-level fixes: small typed rewrites, kept only if the rebuilt project has fewer errors
            if (repairAllowed(opt) && currentKind == MavenCompiler.Kind.COMPILATION && diag.hasCompilerErrors() && currentBuild != null) {
                hooks.stage(JobStatus.VALIDATING, 90);
                SourceFixService.Outcome fo = fixService.fix(new SourceFixService.Request(decInput.sourceOut(), currentBuild, work, logs, settings,
                        dec, diag, repairLimit(opt), cancelled));
                if (fo.attempted() > 0) {
                    Map<String, Object> fx = new LinkedHashMap<>();
                    fx.put("attempted", fo.attempted()); fx.put("accepted", fo.accepted()); fx.put("files", fo.details());
                    val.put("fixes", fx);
                }
                if (fo.changed()) {
                    dec = fo.dec();
                    writeDecompilationReport(reports, reportsDir, dec);
                    diag = fo.diag();
                    rebuiltClasses = fo.kind() == MavenCompiler.Kind.SUCCESS && fo.buildDir() != null ? fo.buildDir().resolve("target/classes") : null;
                    log.info("VALIDATING", "source fixes kept for " + fo.accepted() + " of " + fo.attempted() + " file(s)");
                    if (shippedPomUsed && fo.kind() == MavenCompiler.Kind.SUCCESS) { buildStatus = "SUCCESS"; r1Success = true; }
                    else if (!shippedPomUsed && fo.kind() == MavenCompiler.Kind.SUCCESS)
                        val.put("interpretation", "After source fixes the sources compile with the bundled/available libraries; the shipped pom still has dependency problems");
                } else if (fo.attempted() > 0) log.info("VALIDATING", "source fixes tried for " + fo.attempted() + " file(s); none improved the build");
            }
            val.put("equivalence", writeEquivalence(reports, reportsDir, classesDir, classes, rebuiltClasses, warnings));
            val.put("compilerErrors", diag.errors().stream().limit(500).map(ReconstructionPipeline::withHint).toList());
            val.put("unresolvedSymbols", diag.unresolvedSymbols());
            val.put("missingPackages", CompilerDiagnosticsParser.suggest(diag.missingPackages(), known));
            val.put("dependencyResolutionErrors", diag.resolutionErrors());
            if (r1.kind() == MavenCompiler.Kind.SUCCESS || r1Success) {
                for (DecompilationOrchestrator.ClassResult c : dec.results()) compileStatus.put(c.hostClass(), "COMPILED");
            } else if (!diag.failedFiles().isEmpty()) {
                for (DecompilationOrchestrator.ClassResult c : dec.results())
                    compileStatus.put(c.hostClass(), diag.failedFiles().contains(c.sourcePath()) ? "FAILED" : "NOT_VERIFIED");
            }
        } else if (opt.validationEnabled()) {
            buildStatus = "SKIPPED_NO_SOURCES";
        }
        if (!val.containsKey("equivalence")) val.put("equivalence", writeEquivalence(reports, reportsDir, classesDir, classes, null, warnings));
        val.put("buildStatus", buildStatus);
        val.put("totalSourceFiles", dec.results().size());
        reports.write(reportsDir, "validation.json", val);

        int compiled = (int) compileStatus.values().stream().filter("COMPILED"::equals).count();
        int failedFiles = (int) compileStatus.values().stream().filter("FAILED"::equals).count();

        // ============ PACKAGING
        hooks.stage(JobStatus.PACKAGING, 92);
        JobStatus status;
        long sourcesOk = dec.count(SourceValidator.SUCCESS);   // after any repair
        boolean allSources = sourcesOk == dec.results().size() && !dec.results().isEmpty();
        boolean validated = !opt.validationEnabled() || "SUCCESS".equals(buildStatus);
        if (allSources && validated) status = JobStatus.COMPLETED;
        else if (anySource) status = JobStatus.PARTIAL_SUCCESS;
        else status = JobStatus.FAILED;
        String message = status == JobStatus.COMPLETED ? null : summarize(dec, buildStatus, opt);

        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("Decompiled successfully", dec.count(SourceValidator.SUCCESS));
        counts.put("Partial (marked in source)", dec.count(SourceValidator.PARTIAL));
        counts.put("Failed", dec.count(SourceValidator.FAILED));
        counts.put("Missing", dec.count(SourceValidator.MISSING));
        String buildText = switch (buildStatus) {
            case "SUCCESS" -> "The reconstructed project compiled successfully in an isolated Maven build.";
            case "SKIPPED", "SKIPPED_NO_SOURCES" -> "Compilation was not verified (validation skipped).";
            default -> "The isolated Maven build ended with **" + buildStatus + "**; see `reports/validation.json`.";
        };
        String sha = Fs.sha256(req.jar());
        Files.writeString(project.resolve("README.md"), ReadmeGenerator.generate(req.originalName(), sha, status.name(), counts, deps, warnings, buildText));
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("jobId", req.jobId()); summary.put("status", status); summary.put("sha256", sha);
        summary.put("buildStatus", buildStatus); summary.put("message", message); summary.put("warnings", warnings);
        reports.write(reportsDir, "summary.json", summary);
        Path zip = req.jobDir().resolve("result.zip");
        packager.zip(project, zip);

        List<ClassOutcome> outcomes = new ArrayList<>();
        for (DecompilationOrchestrator.ClassResult c : dec.results()) {
            String comp = compileStatus.getOrDefault(c.hostClass(), opt.validationEnabled() ? "NOT_VERIFIED" : "NOT_VALIDATED");
            outcomes.add(new ClassOutcome(c.hostClass().replace('/', '.'), c.packageName(), c.hostClass() + ".class", c.majorVersion(),
                    c.status(), c.engine(), c.sourcePath(), comp));
        }
        return new Outcome(status, message, outcomes, deps, buildStatus, compiled, failedFiles, zip);
    }


    private static void writeDecompilationReport(ReportService reports, Path reportsDir, DecompilationOrchestrator.Output dec) throws IOException {
        Map<String, Object> decReport = new LinkedHashMap<>();
        decReport.put("primaryEngine", dec.primaryEngine());
        decReport.put("fallbackEngine", dec.fallbackEngine());
        decReport.put("classes", dec.results().size());
        decReport.put("success", dec.count(SourceValidator.SUCCESS));
        decReport.put("partial", dec.count(SourceValidator.PARTIAL));
        decReport.put("failed", dec.count(SourceValidator.FAILED));
        decReport.put("missing", dec.count(SourceValidator.MISSING));
        decReport.put("fallbackAttempted", dec.fallbackAttempted());
        decReport.put("fallbackImproved", dec.fallbackImproved());
        decReport.put("notes", dec.notes());
        decReport.put("results", dec.results());
        reports.write(reportsDir, "decompilation.json", decReport);
    }

    /**
     * Compares the original classes with the recompiled ones and writes reports/equivalence.json. Needs a fully compiled build;
     * otherwise the report says why there is nothing to compare. Never fails the job.
     */
    private static Map<String, Object> writeEquivalence(ReportService reports, Path reportsDir, Path classesDir, List<ClassMetadata> classes,
                                                        Path rebuilt, List<String> warnings) throws IOException {
        Map<String, Object> doc = new LinkedHashMap<>();
        if (rebuilt == null || !Files.isDirectory(rebuilt)) {
            doc.put("available", false);
            doc.put("reason", "The project did not compile completely (or validation was skipped), so there are no compiled classes to compare.");
        } else {
            try {
                Map<String, Path> original = new LinkedHashMap<>();
                for (ClassMetadata c : classes) {
                    if (c.parseFailed() || c.internalName() == null || c.internalName().endsWith("module-info")) continue;
                    original.put(c.internalName(), classesDir.resolve(c.classFilePath()));   // classFilePath is relative to the extraction folder
                }
                BytecodeEquivalence.Result r = BytecodeEquivalence.compare(original, rebuilt);
                doc.put("available", true);
                doc.put("disclaimer", "A similarity measure of structure and behaviour fingerprints, not a proof of equivalence. "
                        + "A different compiler version or a decompiler rewrite changes instruction details without changing behaviour.");
                doc.put("summary", r.summary());
                doc.put("classes", r.classes());
                doc.put("notes", r.notes());
            } catch (Exception e) {
                doc.clear();
                doc.put("available", false);
                doc.put("reason", "Comparison failed: " + e);
                warnings.add("Bytecode comparison could not run: " + e);
            }
        }
        reports.write(reportsDir, "equivalence.json", doc);
        Map<String, Object> brief = new LinkedHashMap<>();
        brief.put("available", doc.get("available"));
        if (doc.get("summary") != null) brief.put("summary", doc.get("summary"));
        return brief;
    }

    /** Repair runs only when both the server setting and the job option allow it. */
    private boolean repairAllowed(Options opt) { return props.validation().repairEnabled() && opt.repair(); }

    /** A job may lower the server cap but never raise it. */
    private int repairLimit(Options opt) {
        int cap = props.validation().maxRepairClasses();
        return opt.maxRepairClasses() > 0 ? Math.min(opt.maxRepairClasses(), cap) : cap;
    }

    private static Map<String, Object> withHint(CompilerDiagnosticsParser.Diagnostic d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("file", d.file()); m.put("line", d.line()); m.put("column", d.column()); m.put("message", d.message());
        DiagnosticHints.hint(d.message()).ifPresent(h -> m.put("hint", h));
        return m;
    }

    private static Map<String, Object> describe(MavenCompiler.Result r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", r.name()); m.put("exitCode", r.exitCode()); m.put("result", r.kind()); m.put("log", r.log().getFileName().toString());
        m.put("errorCount", r.diagnostics().errors().size());
        return m;
    }

    private static String summarize(DecompilationOrchestrator.Output d, String build, Options o) {
        return d.count(SourceValidator.SUCCESS) + " of " + d.results().size() + " classes decompiled cleanly ("
                + d.count(SourceValidator.PARTIAL) + " partial, " + d.count(SourceValidator.FAILED) + " failed, "
                + d.count(SourceValidator.MISSING) + " missing); build: " + build;
    }
}
