package com.zolkric.jarreconstructor.dependency.analyzer;

import com.zolkric.jarreconstructor.common.ProcessRunner;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Runs the JDK's own jdeps in a child process to list the JDK modules the application classes depend on. */
@Component
public class JdepsRunner {
    private static final Pattern LINE = Pattern.compile("->\\s+([a-z][a-z0-9_.]*)\\s*$");

    public Optional<Set<String>> modules(Path classesDir, Path log, BooleanSupplier cancelled) {
        Path jdeps = Path.of(System.getProperty("java.home"), "bin", "jdeps");
        if (!Files.isExecutable(jdeps)) return Optional.empty();
        Path out = log.resolveSibling("jdeps-output.txt");
        try {
            Files.deleteIfExists(out);
            ProcessRunner.Result r = ProcessRunner.run(List.of(jdeps.toString(), "--ignore-missing-deps", "-q", "-summary",
                    classesDir.toString()), classesDir, out, Duration.ofMinutes(3), cancelled);
            if (r.exitCode() != 0) return Optional.empty();
            Set<String> mods = new TreeSet<>();
            for (String line : Files.readAllLines(out)) {
                Matcher m = LINE.matcher(line.trim());
                if (m.find() && (m.group(1).startsWith("java.") || m.group(1).startsWith("jdk."))) mods.add(m.group(1));
            }
            return Optional.of(mods);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }
}
