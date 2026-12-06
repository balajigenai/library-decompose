package com.zolkric.jarreconstructor.dependency.analyzer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Class-package to artifact mapping used for Level 2 (HIGH) and Level 3 (PROBABLE) identification. */
@Component
public class KnownLibraries {
    public record Entry(String prefix, String groupId, String artifactId) {}

    private final List<Entry> entries = new ArrayList<>();
    private final List<String[]> groupPatterns = new ArrayList<>();   // {artifactPrefix, groupId}, longest first

    public KnownLibraries() {
        try (InputStream in = KnownLibraries.class.getResourceAsStream("/known-libraries.csv")) {
            if (in == null) return;
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line; (line = r.readLine()) != null; ) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split(",", -1);
                if (p.length < 3) continue;
                entries.add(new Entry(p[0].trim(), p[1].trim(), p[2].trim().isEmpty() ? null : p[2].trim()));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read known-libraries.csv", e);
        }
        entries.sort(Comparator.comparingInt((Entry e) -> e.prefix().length()).reversed());
        try (InputStream in = KnownLibraries.class.getResourceAsStream("/known-artifact-groups.csv")) {
            if (in != null) {
                BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (String line; (line = r.readLine()) != null; ) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    String[] p = line.split(",", -1);
                    if (p.length >= 2) groupPatterns.add(new String[]{p[0].trim(), p[1].trim()});
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read known-artifact-groups.csv", e);
        }
        groupPatterns.sort(Comparator.comparingInt((String[] e) -> e[0].length()).reversed());
    }

    public Optional<Entry> match(String internalName) {
        for (Entry e : entries) if (internalName.startsWith(e.prefix())) return Optional.of(e);
        return Optional.empty();
    }

    /** Group for a well-known artifact id, if the table knows it. */
    public Optional<String> groupFor(String artifactId) {
        for (Entry e : entries) if (artifactId.equals(e.artifactId())) return Optional.of(e.groupId());
        return Optional.empty();
    }

    /** Heuristic group for a jar file's artifact name (e.g. spring-security-core). Callers must treat the result as PROBABLE. */
    public Optional<String> groupByArtifactPattern(String artifactId) {
        for (String[] p : groupPatterns) if (artifactId.startsWith(p[0])) return Optional.of(p[1]);
        return Optional.empty();
    }
}
