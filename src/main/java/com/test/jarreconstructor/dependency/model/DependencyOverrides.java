package com.test.jarreconstructor.dependency.model;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Dependency corrections set by the job owner: PIN gives a dependency fixed coordinates (replacing or adding one),
 * EXCLUDE removes it. Plain code, so validation and application can be tested without Spring or a database.
 * Nothing here fetches anything; whether a pinned dependency is available is decided later by the resolver.
 */
public final class DependencyOverrides {
    private DependencyOverrides() {}

    public static final String FILE = "dependency-overrides.json";
    public static final int MAX_ENTRIES = 200;
    public static final String METHOD = "USER_OVERRIDE";
    public static final String PIN = "PIN";
    public static final String EXCLUDE = "EXCLUDE";

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.-]{1,128}");
    private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9_.+-]{1,64}");
    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * One correction. For PIN, group, artifact and version are the coordinates to use. For EXCLUDE, group (optional)
     * and artifact name the dependency to drop. {@code replacesGroupId} / {@code replacesArtifactId} name the listed
     * entry a PIN replaces when it is not the same as the new coordinates (for example an entry without a group).
     */
    public record Override(String action, String groupId, String artifactId, String version,
                           String replacesGroupId, String replacesArtifactId) {
        Override normalised() {
            return new Override(action == null ? null : action.trim().toUpperCase(Locale.ROOT), blank(groupId), blank(artifactId),
                    blank(version), blank(replacesGroupId), blank(replacesArtifactId));
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    /** The "group:artifact" key used to match entries; a missing part is empty. */
    public static String key(String g, String a) { return (g == null ? "" : g) + ":" + (a == null ? "" : a); }

    /** The first problem found, or null when the list is acceptable. {@code jdkKeys} are "group:artifact" keys of JDK entries. */
    public static String validate(List<Override> list, Set<String> jdkKeys) {
        if (list == null) return "The list of corrections is missing";
        if (list.size() > MAX_ENTRIES) return "At most " + MAX_ENTRIES + " corrections are allowed";
        Set<String> seen = new HashSet<>();
        int n = 0;
        for (Override raw : list) {
            n++;
            if (raw == null) return "Correction " + n + " is empty";
            Override o = raw.normalised();
            String at = "Correction " + n + ": ";
            if (!PIN.equals(o.action()) && !EXCLUDE.equals(o.action())) return at + "action must be PIN or EXCLUDE";
            if (o.artifactId() == null) return at + "artifactId is required";
            if (!NAME.matcher(o.artifactId()).matches()) return at + "artifactId has characters that are not allowed";
            if (o.groupId() != null && !NAME.matcher(o.groupId()).matches()) return at + "groupId has characters that are not allowed";
            if (PIN.equals(o.action())) {
                if (o.groupId() == null) return at + "groupId is required";
                if (o.version() == null) return at + "version is required";
                if (!VERSION.matcher(o.version()).matches()) return at + "version has characters that are not allowed";
            }
            if (o.replacesGroupId() != null && !NAME.matcher(o.replacesGroupId()).matches()) return at + "replacesGroupId has characters that are not allowed";
            if (o.replacesArtifactId() != null && !NAME.matcher(o.replacesArtifactId()).matches()) return at + "replacesArtifactId has characters that are not allowed";
            if (!seen.add(key(o.groupId(), o.artifactId()))) return at + "the same dependency is corrected twice";
            String target = o.replacesArtifactId() != null ? key(o.replacesGroupId(), o.replacesArtifactId()) : key(o.groupId(), o.artifactId());
            if (jdkKeys != null && (jdkKeys.contains(target) || jdkKeys.contains(key(o.groupId(), o.artifactId()))))
                return at + "JDK entries cannot be changed";
        }
        return null;
    }

    /** Applies the corrections in order. JDK entries are never touched. The input list is not changed. */
    public static List<DependencyRecord> apply(List<DependencyRecord> deps, List<Override> overrides) {
        List<DependencyRecord> out = new ArrayList<>(deps);
        if (overrides == null) return out;
        for (Override raw : overrides) {
            Override o = raw.normalised();
            if (EXCLUDE.equals(o.action())) {
                String k = key(o.groupId(), o.artifactId());
                out.removeIf(d -> !d.isJdk() && key(d.groupId(), d.artifactId()).equals(k));
            } else if (PIN.equals(o.action())) {
                String target = o.replacesArtifactId() != null ? key(o.replacesGroupId(), o.replacesArtifactId()) : key(o.groupId(), o.artifactId());
                int at = -1;
                for (int i = 0; i < out.size(); i++) {
                    DependencyRecord d = out.get(i);
                    if (!d.isJdk() && key(d.groupId(), d.artifactId()).equals(target)) { at = i; break; }
                }
                String type = at >= 0 ? out.get(at).type() : "EXTERNAL";
                String scope = at >= 0 && out.get(at).scope() != null ? out.get(at).scope() : "compile";
                DependencyRecord pinned = new DependencyRecord(o.groupId(), o.artifactId(), o.version(), type, METHOD,
                        DependencyRecord.CONFIRMED, "UNRESOLVED_COORDINATES", "Set by the job owner", scope);
                String pk = key(o.groupId(), o.artifactId());
                DependencyRecord replaced = at >= 0 ? out.get(at) : null;
                if (at >= 0) out.set(at, pinned); else out.add(pinned);
                // no second entry with the same coordinates
                out.removeIf(d -> d != pinned && d != replaced && !d.isJdk() && key(d.groupId(), d.artifactId()).equals(pk));
            }
        }
        return out;
    }

    /** Reads the saved corrections of a job; an empty list when there is no file. Throws when the file cannot be understood. */
    public static List<Override> read(Path jobDir) throws IOException {
        Path f = jobDir.resolve(FILE);
        if (!Files.isRegularFile(f)) return List.of();
        List<Override> list = JSON.readValue(Files.readAllBytes(f), JSON.getTypeFactory().constructCollectionType(List.class, Override.class));
        List<Override> out = new ArrayList<>();
        for (Override o : list) if (o != null) out.add(o.normalised());
        return out;
    }

    /** Replaces the saved corrections; an empty list removes the file. */
    public static void write(Path jobDir, List<Override> list) throws IOException {
        Path f = jobDir.resolve(FILE);
        if (list == null || list.isEmpty()) { Files.deleteIfExists(f); return; }
        List<Override> clean = new ArrayList<>();
        for (Override o : list) clean.add(o.normalised());
        Files.createDirectories(jobDir);
        Path tmp = jobDir.resolve(FILE + ".tmp");
        Files.write(tmp, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(clean).getBytes(StandardCharsets.UTF_8));
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }
}
