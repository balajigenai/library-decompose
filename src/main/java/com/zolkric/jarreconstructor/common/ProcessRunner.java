package com.zolkric.jarreconstructor.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Runs a child process with a hard timeout, cancellation polling, and a scrubbed environment. */
public final class ProcessRunner {
    public record Result(int exitCode, boolean timedOut, boolean cancelled) {}
    /** Upper-case names; matching is case-insensitive because Windows calls it "Path". No proxy or credential variables. */
    private static final Set<String> KEEP_ENV = Set.of("PATH", "JAVA_HOME", "HOME", "LANG", "MAVEN_HOME", "M2_HOME",
            // needed to start cmd.exe / mvn.cmd and to resolve user folders on Windows
            "SYSTEMROOT", "WINDIR", "COMSPEC", "PATHEXT", "TEMP", "TMP", "USERPROFILE", "APPDATA", "LOCALAPPDATA", "HOMEDRIVE", "HOMEPATH");

    private ProcessRunner() {}

    public static Result run(List<String> cmd, Path workDir, Path logFile, Duration timeout, BooleanSupplier cancelled)
            throws IOException, InterruptedException {
        Files.createDirectories(logFile.getParent());
        Files.createDirectories(workDir);
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(workDir.toFile()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()));
        pb.environment().keySet().removeIf(k -> !KEEP_ENV.contains(k.toUpperCase(java.util.Locale.ROOT)));
        Process p = pb.start();
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            if (p.waitFor(500, TimeUnit.MILLISECONDS)) return new Result(p.exitValue(), false, false);
            if (cancelled.getAsBoolean()) { kill(p); return new Result(-1, false, true); }
            if (System.nanoTime() > deadline) { kill(p); return new Result(-1, true, false); }
        }
    }

    private static void kill(Process p) {
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
    }
}
