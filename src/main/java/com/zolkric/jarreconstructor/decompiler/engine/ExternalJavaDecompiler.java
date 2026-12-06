package com.zolkric.jarreconstructor.decompiler.engine;

import com.zolkric.jarreconstructor.common.ProcessRunner;
import com.zolkric.jarreconstructor.decompiler.api.DecompilationRequest;
import com.zolkric.jarreconstructor.decompiler.api.DecompilationResult;
import com.zolkric.jarreconstructor.decompiler.api.DecompilerEngine;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

/**
 * Runs a decompiler in its own JVM. Untrusted bytecode is therefore parsed outside the API/worker JVM, with
 * its own heap limit, hard timeout and scrubbed environment (and, in deployment, inside the worker container).
 */
public abstract class ExternalJavaDecompiler implements DecompilerEngine {
    private final String name;
    private final String configuredJar;
    private final String locatorClass;

    protected ExternalJavaDecompiler(String name, String configuredJar, String locatorClass) {
        this.name = name;
        this.configuredJar = configuredJar;
        this.locatorClass = locatorClass;
    }

    @Override public String getEngineName() { return name; }

    @Override public boolean supports(DecompilationRequest request) { return locateJar() != null; }

    protected Path locateJar() {
        if (configuredJar != null && !configuredJar.isBlank()) {
            Path p = Path.of(configuredJar).toAbsolutePath();
            if (Files.isRegularFile(p)) return p;
        }
        try {   // development fallback: the dependency jar on the classpath
            Path p = Path.of(Class.forName(locatorClass).getProtectionDomain().getCodeSource().getLocation().toURI());
            if (Files.isRegularFile(p) && p.toString().endsWith(".jar")) return p;
        } catch (ClassNotFoundException | URISyntaxException | RuntimeException ignored) { }
        return null;
    }

    protected abstract List<String> command(Path jar, DecompilationRequest r, Path input, Path outDir);

    protected abstract boolean inputMustBeJar();

    @Override
    public DecompilationResult decompile(DecompilationRequest r) {
        Path jar = locateJar();
        if (jar == null) return new DecompilationResult(name, -1, false, false, name + " jar not found");
        Path stage = null;
        try {
            Files.createDirectories(r.outputDir());
            Path input;
            if (r.classFiles() == null && !inputMustBeJar()) {
                input = r.classesDir();
            } else {
                stage = Files.createTempDirectory(r.outputDir().getParent() == null ? r.outputDir() : r.outputDir().getParent(), "stage-");
                input = inputMustBeJar() ? buildJar(r, stage.resolve("input.jar")) : copyClasses(r, stage.resolve("classes"));
            }
            List<String> cmd = command(jar, r, input, r.outputDir());
            ProcessRunner.Result res = ProcessRunner.run(cmd, r.outputDir(), r.logFile(), r.timeout(), r.cancelled());
            return new DecompilationResult(name, res.exitCode(), res.timedOut(), res.cancelled(), null);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return new DecompilationResult(name, -1, false, false, e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            if (stage != null) {
                try (Stream<Path> s = Files.walk(stage)) {
                    for (Path p : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(p);
                } catch (IOException ignored) { }
            }
        }
    }

    private Path copyClasses(DecompilationRequest r, Path dir) throws IOException {
        for (String rel : r.classFiles()) {
            Path to = dir.resolve(rel);
            Files.createDirectories(to.getParent());
            Files.copy(r.classesDir().resolve(rel), to, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.createDirectories(dir);
        return dir;
    }

    private Path buildJar(DecompilationRequest r, Path jar) throws IOException {
        List<String> files = new ArrayList<>();
        if (r.classFiles() == null) {
            try (Stream<Path> s = Files.walk(r.classesDir())) {
                s.filter(p -> p.toString().endsWith(".class")).forEach(p -> files.add(r.classesDir().relativize(p).toString().replace('\\', '/')));
            }
        } else {
            files.addAll(r.classFiles());
        }
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            for (String rel : files) {
                out.putNextEntry(new JarEntry(rel));
                Files.copy(r.classesDir().resolve(rel), out);
                out.closeEntry();
            }
        }
        return jar;
    }

    protected String javaBin() { return Path.of(System.getProperty("java.home"), "bin", "java").toString(); }
}
