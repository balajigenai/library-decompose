package com.zolkric.jarreconstructor.validation.compiler;

import com.zolkric.jarreconstructor.common.ProcessRunner;
import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import com.zolkric.jarreconstructor.validation.diagnostics.CompilerDiagnosticsParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Component;

/**
 * Compiles the reconstructed project with Maven in a child process (never in the API/worker JVM). Offline by default:
 * dependencies and plugins must already be in the approved local repository.
 */
@Component
public class MavenCompiler {
    public enum Kind { SUCCESS, COMPILATION, DEPENDENCY_RESOLUTION, TIMEOUT, ENVIRONMENT, CANCELLED }

    public record Result(String name, int exitCode, Kind kind, Path log, CompilerDiagnosticsParser.Result diagnostics) {}

    private final JarReconProperties.Validation cfg;

    public MavenCompiler(JarReconProperties props) { this.cfg = props.validation(); }

    public Path writeSettings(Path file) throws IOException {
        StringBuilder s = new StringBuilder("<settings>\n  <localRepository>").append(repo()).append("</localRepository>\n");
        s.append("  <offline>").append(cfg.offline()).append("</offline>\n");
        if (!cfg.offline() && cfg.mirrorUrl() != null && !cfg.mirrorUrl().isBlank()) {
            s.append("  <mirrors><mirror><id>approved</id><mirrorOf>*</mirrorOf><url>").append(cfg.mirrorUrl()).append("</url></mirror></mirrors>\n");
        }
        s.append("</settings>\n");
        Files.createDirectories(file.getParent());
        Files.writeString(file, s.toString());
        return file;
    }

    public Path repo() {
        return Path.of(cfg.localRepo().replaceFirst("^~", System.getProperty("user.home"))).toAbsolutePath();
    }

    public Result compile(String name, Path projectDir, String pomFile, Path settings, Path log, BooleanSupplier cancelled)
            throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>(launcher(cfg.mavenCommand()));
        cmd.addAll(List.of("-B", "-ntp", "-s", settings.toString()));
        if (cfg.offline()) cmd.add("-o");
        if (pomFile != null) { cmd.add("-f"); cmd.add(pomFile); }
        cmd.addAll(List.of("-DskipTests", "compile"));
        ProcessRunner.Result r;
        try {
            r = ProcessRunner.run(cmd, projectDir, log, Duration.ofMinutes(cfg.timeoutMinutes()), cancelled);
        } catch (IOException e) {
            // Maven could not be started at all (not installed, wrong path): report it, do not fail the whole job.
            String msg = "Cannot start Maven using '" + cfg.mavenCommand() + "': " + e.getMessage()
                    + ". Install Maven or set jarrecon.validation.maven-command / JARRECON_MAVEN to the full path of mvn (mvn.cmd on Windows).";
            Files.createDirectories(log.getParent());
            Files.writeString(log, msg + System.lineSeparator(), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            return new Result(name, -1, Kind.ENVIRONMENT, log,
                    new CompilerDiagnosticsParser.Result(List.of(), java.util.Set.of(), java.util.Set.of(), List.of(msg), java.util.Set.of()));
        }
        List<String> lines = Files.exists(log) ? readTail(log) : List.of();
        CompilerDiagnosticsParser.Result diag = CompilerDiagnosticsParser.parse(lines);
        Kind kind;
        if (r.cancelled()) kind = Kind.CANCELLED;
        else if (r.timedOut()) kind = Kind.TIMEOUT;
        else if (r.exitCode() == 0) kind = Kind.SUCCESS;
        else if (diag.hasCompilerErrors()) kind = Kind.COMPILATION;
        else if (!diag.resolutionErrors().isEmpty()) kind = Kind.DEPENDENCY_RESOLUTION;
        else kind = Kind.ENVIRONMENT;
        return new Result(name, r.exitCode(), kind, log, diag);
    }

    /** On Windows, mvn is a .cmd script that CreateProcess cannot start directly, so it goes through cmd.exe. */
    static List<String> launcher(String command) {
        boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
        String lower = command.toLowerCase(java.util.Locale.ROOT);
        if (windows && !lower.endsWith(".exe")) return List.of("cmd.exe", "/c", command);
        return List.of(command);
    }

    private static List<String> readTail(Path log) throws IOException {
        List<String> all = Files.readAllLines(log, java.nio.charset.StandardCharsets.UTF_8);
        return all.size() > 200_000 ? all.subList(all.size() - 200_000, all.size()) : all;
    }
}
