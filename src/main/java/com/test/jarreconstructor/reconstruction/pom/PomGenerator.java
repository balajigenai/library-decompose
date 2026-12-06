package com.test.jarreconstructor.reconstruction.pom;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.test.jarreconstructor.dependency.model.DependencyRecord;

/** Generates the reconstructed pom.xml and the validation-only pom. */
public final class PomGenerator {
    private PomGenerator() {}

    public record Coordinates(String groupId, String artifactId, String version) {}

    /** Spring Boot application facts from the original manifest. {@code version} may be null for very old archives. */
    public record Boot(String version, String startClass) {}

    /**
     * Shipped pom: every dependency with complete coordinates, nested jars included as ordinary Maven dependencies,
     * everything else as a TODO comment so nothing is silently dropped.
     */
    public static String shipped(Coordinates c, int release, String compilerPluginVersion, List<DependencyRecord> deps,
                                 String note) {
        return shipped(c, release, compilerPluginVersion, deps, note, null);
    }

    /** With {@code boot} set, the pom inherits spring-boot-starter-parent and builds a runnable jar via the Boot plugin. */
    public static String shipped(Coordinates c, int release, String compilerPluginVersion, List<DependencyRecord> deps,
                                 String note, Boot boot) {
        StringBuilder s = header(c, release, compilerPluginVersion, boot);
        // The Boot repackage step puts its own jarmode jar into BOOT-INF/lib; listing it as a dependency as well makes the
        // build fail with "Duplicate library spring-boot-jarmode-tools-<version>.jar".
        boolean plugin = boot != null && boot.version() != null;
        List<DependencyRecord> listed = plugin ? deps.stream().filter(d -> !REPACKAGE_ADDED.contains(d.ga())).toList() : deps;
        s.insert(s.indexOf("  <build>"), dependencies(listed, null, true));
        footer(s, note);
        return s.toString();
    }

    /** Libraries the Spring Boot repackage step adds to the jar itself; they must not be project dependencies. */
    public static final java.util.Set<String> REPACKAGE_ADDED = java.util.Set.of(
            "org.springframework.boot:spring-boot-jarmode-tools", "org.springframework.boot:spring-boot-jarmode-layertools");

    /**
     * Validation pom: dependencies found in the approved repository plus bundled jars as system-scope files, so
     * dependency problems can be told apart from decompilation problems. Never shipped.
     */
    public static String validation(Coordinates c, int release, String compilerPluginVersion, List<DependencyRecord> deps,
                                    Map<String, Path> nestedJarFiles) {
        StringBuilder s = header(c, release, compilerPluginVersion, null);   // no parent: must build offline without it
        s.insert(s.indexOf("  <build>"), dependencies(deps, nestedJarFiles, false));
        footer(s, "validation-only pom: bundled jars are referenced as system-scope files");
        return s.toString();
    }

    private static StringBuilder header(Coordinates c, int release, String compilerPluginVersion, Boot boot) {
        StringBuilder s = new StringBuilder();
        s.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        s.append("<project xmlns=\"http://maven.apache.org/POM/4.0.0\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n");
        s.append("         xsi:schemaLocation=\"http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd\">\n");
        s.append("  <modelVersion>4.0.0</modelVersion>\n\n");
        boolean parent = boot != null && boot.version() != null;
        if (parent) {
            s.append("  <parent>\n    <groupId>org.springframework.boot</groupId>\n    <artifactId>spring-boot-starter-parent</artifactId>\n");
            s.append("    <version>").append(x(boot.version())).append("</version>\n    <relativePath/>\n  </parent>\n\n");
        }
        s.append("  <groupId>").append(x(c.groupId())).append("</groupId>\n");
        s.append("  <artifactId>").append(x(c.artifactId())).append("</artifactId>\n");
        s.append("  <version>").append(x(c.version())).append("</version>\n");
        s.append("  <packaging>jar</packaging>\n\n");
        s.append("  <properties>\n");
        s.append("    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>\n");
        s.append("    <maven.compiler.release>").append(release).append("</maven.compiler.release>\n");
        if (boot != null) s.append("    <java.version>").append(release).append("</java.version>\n");
        s.append("  </properties>\n\n");
        s.append("  <build>\n    <plugins>\n      <plugin>\n");
        s.append("        <groupId>org.apache.maven.plugins</groupId>\n        <artifactId>maven-compiler-plugin</artifactId>\n");
        s.append("        <version>").append(x(compilerPluginVersion)).append("</version>\n");
        s.append("        <configuration>\n          <release>${maven.compiler.release}</release>\n");
        s.append("          <showWarnings>false</showWarnings>\n          <maxerrs>1000</maxerrs>\n        </configuration>\n");
        s.append("      </plugin>\n");
        if (parent) {
            s.append("      <plugin>\n        <groupId>org.springframework.boot</groupId>\n        <artifactId>spring-boot-maven-plugin</artifactId>\n");
            if (boot.startClass() != null)
                s.append("        <configuration>\n          <mainClass>").append(x(boot.startClass())).append("</mainClass>\n        </configuration>\n");
            s.append("        <executions><execution><goals><goal>repackage</goal></goals></execution></executions>\n      </plugin>\n");
        }
        s.append("    </plugins>\n  </build>\n");
        return s;
    }

    private static void footer(StringBuilder s, String note) {
        s.append("  <!-- ").append(x(note.replace("--", "- -"))).append(" -->\n</project>\n");
    }

    private static String dependencies(List<DependencyRecord> deps, Map<String, Path> nested, boolean shipped) {
        StringBuilder d = new StringBuilder("\n  <dependencies>\n");
        for (DependencyRecord r : deps) {
            if (r.isJdk()) continue;
            String why = r.confidence() + ", " + r.method() + ", " + r.resolution();
            if (!shipped) {
                Path f = "NESTED".equals(r.type()) ? findNested(nested, r) : null;
                if (f != null) {
                    // every bundled jar goes on the compile classpath, even when its Maven coordinates are unknown
                    String g = r.groupId() != null ? r.groupId() : "bundled";
                    String v = r.version() != null ? r.version() : "0";
                    d.append("    <!-- ").append(x(why)).append(" -->\n");
                    d.append("    <dependency>\n      <groupId>").append(x(g)).append("</groupId>\n      <artifactId>")
                            .append(x(r.artifactId())).append("</artifactId>\n      <version>").append(x(v))
                            .append("</version>\n      <scope>system</scope>\n      <systemPath>").append(x(f.toAbsolutePath().toString()))
                            .append("</systemPath>\n    </dependency>\n");
                } else if ("RESOLVED".equals(r.resolution()) && r.hasCoordinates()) {
                    d.append(dep(r, why));
                }
                continue;
            }
            if (r.hasCoordinates()) d.append(dep(r, why));
            else d.append("    <!-- TODO unresolved (").append(x(why.replace("--", "- -"))).append("): ")
                    .append(x(String.valueOf(r.evidence()).replace("--", "- -"))).append(" -->\n");
        }
        return d.append("  </dependencies>\n\n").toString();
    }

    private static Path findNested(Map<String, Path> nested, DependencyRecord r) {
        if (nested == null || r.artifactId() == null) return null;
        if (r.version() != null) {
            Path exact = nested.get(r.artifactId() + "-" + r.version() + ".jar");
            if (exact != null) return exact;
        }
        for (Map.Entry<String, Path> e : nested.entrySet())
            if (e.getKey().startsWith(r.artifactId() + "-") || e.getKey().equals(r.artifactId() + ".jar")) return e.getValue();
        return null;
    }

    private static String dep(DependencyRecord r, String why) {
        StringBuilder d = new StringBuilder("    <!-- ").append(x(why.replace("--", "- -"))).append(" -->\n    <dependency>\n");
        d.append("      <groupId>").append(x(r.groupId())).append("</groupId>\n");
        d.append("      <artifactId>").append(x(r.artifactId())).append("</artifactId>\n");
        d.append("      <version>").append(x(r.version())).append("</version>\n");
        if (r.scope() != null && !"compile".equals(r.scope())) d.append("      <scope>").append(x(r.scope())).append("</scope>\n");
        return d.append("    </dependency>\n").toString();
    }

    static String x(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public static String sanitizeArtifactId(String name) {
        String n = name.replaceAll("(?i)\\.jar$", "").replaceAll("-\\d[\\w.+-]*$", "").replaceAll("[^A-Za-z0-9._-]", "-");
        return n.isBlank() ? "reconstructed-library" : n;
    }
}
