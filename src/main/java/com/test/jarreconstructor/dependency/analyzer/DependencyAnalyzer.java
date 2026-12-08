package com.test.jarreconstructor.dependency.analyzer;

import static com.test.jarreconstructor.dependency.model.DependencyRecord.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import org.springframework.stereotype.Component;

import com.test.jarreconstructor.analysis.metadata.ClassMetadata;
import com.test.jarreconstructor.analysis.metadata.JarLayout;
import com.test.jarreconstructor.analysis.metadata.NestedJar;
import com.test.jarreconstructor.dependency.model.DependencyRecord;
import com.test.jarreconstructor.dependency.model.DependencyReport;
import com.test.jarreconstructor.dependency.model.DependencyReport.EmbeddedCoordinates;

/**
 * Confidence-based dependency identification. Nothing is guessed silently: every record states how it was found.
 * Level 1 CONFIRMED: embedded Maven metadata. Level 2 HIGH: known class-package mapping plus a file-name version.
 * Level 3 PROBABLE: only the group (or only a name/version) is known. Level 4 UNRESOLVED: external references only.
 */
@Component
public class DependencyAnalyzer {
    private static final Pattern FILE_VERSION = Pattern.compile("^(.+?)-(\\d[\\w.+-]*)\\.jar$");

    private final KnownLibraries known;
    private final JdepsRunner jdeps;

    public DependencyAnalyzer(KnownLibraries known, JdepsRunner jdeps) {
        this.known = known;
        this.jdeps = jdeps;
    }

    /**
     * {@code suppliedPomsDir}: parent or BOM poms uploaded with the JAR (may be null or missing). {@code repo}: the approved local
     * repository, where parent poms are also looked up (may be null).
     */
    public record Input(Path jar, JarLayout layout, List<ClassMetadata> classes, List<NestedJar> nested, Path classesDir,
                        Path logFile, BooleanSupplier cancelled, Path suppliedPomsDir, Path repo) {
        public Input(Path jar, JarLayout layout, List<ClassMetadata> classes, List<NestedJar> nested, Path classesDir,
                     Path logFile, BooleanSupplier cancelled) {
            this(jar, layout, classes, nested, classesDir, logFile, cancelled, null, null);
        }
    }

    /** Mutable working record. */
    private static final class Dep {
        String g, a, v, type, method, confidence, evidence, scope = "compile", resolution = "UNRESOLVED_COORDINATES";
        String fileArtifact;
        DependencyRecord freeze() { return new DependencyRecord(g, a, v, type, method, confidence, resolution, evidence, scope); }
    }

    private static final class NestedInfo {
        NestedJar jar;
        EmbeddedCoordinates coords;
        String fileArtifact, fileVersion;
        int classCount;
        int usedBy;
    }

    private static java.util.Map<String, Path> suppliedIndex(Path dir) throws IOException {
        if (dir == null || !java.nio.file.Files.isDirectory(dir)) return java.util.Map.of();
        try (var s = java.nio.file.Files.list(dir)) {
            return com.test.jarreconstructor.reconstruction.pom.ManagedVersions.index(
                    s.filter(f -> f.getFileName().toString().endsWith(".xml")).sorted().toList());
        }
    }

    public DependencyReport analyze(Input in) throws IOException {
        List<String> notes = new ArrayList<>();
        notes.add("Library fingerprint matching is not implemented; Level 2 relies on the class-package table and file names.");
        Set<String> appClasses = new HashSet<>();
        for (ClassMetadata c : in.classes()) appClasses.add(c.internalName());

        // ---- the archive's own Maven metadata
        List<EmbeddedCoordinates> embedded = List.of();
        List<EmbeddedMetadataReader.PomDependency> pomDeps = List.of();
        EmbeddedCoordinates main = null;
        try (ZipFile zf = new ZipFile(in.jar().toFile())) {
            embedded = EmbeddedMetadataReader.readCoordinates(zf, in.layout().embeddedPomPropertiesEntries());
            main = pickMain(embedded, in.jar().getFileName().toString());
            if (main != null) {
                String wanted = "META-INF/maven/" + main.groupId() + "/" + main.artifactId() + "/pom.xml";
                if (in.layout().embeddedPomXmlEntries().contains(wanted)) {
                    com.test.jarreconstructor.reconstruction.pom.ManagedVersions inherited = null;
                    EmbeddedMetadataReader.ParentRef pr = EmbeddedMetadataReader.readParent(zf, wanted);
                    if (pr != null) {
                        String key = pr.groupId() + ":" + pr.artifactId() + ":" + pr.version();
                        java.util.Map<String, Path> supplied = suppliedIndex(in.suppliedPomsDir());
                        inherited = com.test.jarreconstructor.reconstruction.pom.ManagedVersions.load(in.repo(), supplied,
                                pr.groupId(), pr.artifactId(), pr.version());
                        if (inherited.available())
                            notes.add("Versions the embedded pom leaves out are taken from its parent " + key + " ("
                                    + (supplied.containsKey(key) ? "supplied with the upload" : "approved repository") + ", "
                                    + inherited.size() + " managed entries).");
                        else
                            notes.add("The embedded pom's parent " + key + " is not available (not uploaded with the JAR and not in the approved "
                                    + "repository). Dependencies whose versions it manages keep no version. Upload the parent pom, and any BOM it imports, with the JAR.");
                        notes.addAll(inherited.notes());
                    }
                    pomDeps = EmbeddedMetadataReader.readDependencies(zf, wanted, inherited);
                }
            }
        }
        if (embedded.size() > 1) notes.add("Multiple embedded Maven coordinates (" + embedded.size() + "): the archive may be shaded.");

        // ---- nested jars: index classes and read their own metadata
        List<NestedInfo> nestedInfos = new ArrayList<>();
        Map<String, String> classOwner = new HashMap<>();
        Map<String, List<String>> dups = new TreeMap<>();
        for (NestedJar nj : in.nested()) {
            NestedInfo ni = new NestedInfo();
            ni.jar = nj;
            Matcher m = FILE_VERSION.matcher(nj.fileName());
            ni.fileArtifact = m.matches() ? m.group(1) : nj.fileName().replaceAll("(?i)\\.jar$", "");
            ni.fileVersion = m.matches() ? m.group(2) : null;
            try (ZipFile zf = new ZipFile(nj.path().toFile())) {
                List<String> props = new ArrayList<>();
                for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                    String n = en.nextElement().getName();
                    if (n.endsWith(".class") && !n.startsWith("META-INF/")) {
                        String cn = n.substring(0, n.length() - 6);
                        ni.classCount++;
                        String prev = classOwner.putIfAbsent(cn, nj.fileName());
                        if (prev != null) dups.computeIfAbsent(cn, k -> new ArrayList<>(List.of(prev))).add(nj.fileName());
                    } else if (n.startsWith("META-INF/maven/") && n.endsWith("/pom.properties")) props.add(n);
                }
                List<EmbeddedCoordinates> cs = EmbeddedMetadataReader.readCoordinates(zf, props);
                for (EmbeddedCoordinates c : cs) if (c.artifactId().equals(ni.fileArtifact)) ni.coords = c;
                if (ni.coords == null && !cs.isEmpty()) ni.coords = cs.get(0);
            } catch (ZipException e) {
                notes.add("Nested JAR could not be read: " + nj.entryName());
            }
            nestedInfos.add(ni);
        }

        // ---- classify every referenced type
        Map<String, Integer> jdkModuleCounts = new TreeMap<>();
        Set<String> external = new TreeSet<>();
        Map<String, NestedInfo> byName = new HashMap<>();
        for (NestedInfo ni : nestedInfos) byName.put(ni.jar.fileName(), ni);
        for (ClassMetadata c : in.classes()) {
            for (String ref : c.referencedTypes()) {
                if (appClasses.contains(ref)) continue;
                String module = JdkPackages.moduleOf(ref);
                if (module != null) { jdkModuleCounts.merge(module, 1, Integer::sum); continue; }
                String owner = classOwner.get(ref);
                if (owner != null) { byName.get(owner).usedBy++; continue; }
                external.add(ref);
            }
        }
        Set<String> jdkModules = new TreeSet<>(jdkModuleCounts.keySet());
        Optional<Set<String>> jd = jdeps.modules(in.classesDir(), in.logFile(), in.cancelled());
        if (jd.isPresent()) {
            for (String m : jd.get()) if (jdkModules.add(m)) jdkModuleCounts.put(m, 0);
        } else {
            notes.add("jdeps was not available or failed; JDK modules come from bytecode references only.");
        }

        LinkedHashMap<String, Dep> deps = new LinkedHashMap<>();

        // ---- JDK
        for (String m : jdkModules) {
            Dep d = new Dep();
            d.g = "jdk"; d.a = m; d.type = "JDK"; d.method = jdkModuleCounts.get(m) > 0 ? "BYTECODE_REFERENCE+JDEPS" : "JDEPS";
            d.confidence = CONFIRMED;
            d.evidence = "JDK module " + m + " (" + jdkModuleCounts.get(m) + " referenced classes), JDK " + Runtime.version().feature();
            deps.put("JDK|" + m, d);
        }

        // ---- nested jars
        Map<String, Set<String>> versionsByArtifact = new TreeMap<>();
        for (NestedInfo ni : nestedInfos) {
            Dep d = new Dep();
            d.type = "NESTED";
            d.fileArtifact = ni.fileArtifact;
            if (ni.coords != null) {
                d.g = ni.coords.groupId(); d.a = ni.coords.artifactId(); d.v = ni.coords.version() != null ? ni.coords.version() : ni.fileVersion;
                d.method = "EMBEDDED_MAVEN_METADATA"; d.confidence = CONFIRMED;
            } else {
                Optional<String> g = known.groupFor(ni.fileArtifact);
                d.a = ni.fileArtifact; d.v = ni.fileVersion;
                if (g.isPresent()) { d.g = g.get(); d.method = "FILENAME+KNOWN_ARTIFACT"; d.confidence = HIGH; }
                else {
                    Optional<String> byPattern = known.groupByArtifactPattern(ni.fileArtifact);
                    if (byPattern.isPresent()) { d.g = byPattern.get(); d.method = "FILENAME+GROUP_PATTERN"; d.confidence = PROBABLE; }
                    else { d.method = "FILENAME_ONLY"; d.confidence = PROBABLE; }
                }
            }
            d.evidence = "bundled " + ni.jar.entryName() + ", " + ni.classCount + " classes, " + ni.usedBy + " referenced by application";
            deps.put("N|" + ni.jar.fileName(), d);
            if (d.v != null) versionsByArtifact.computeIfAbsent(d.a.toLowerCase(Locale.ROOT), k -> new TreeSet<>()).add(d.v);
        }

        // ---- dependencies declared in the archive's own pom (original dependency metadata)
        List<Map<String, Object>> conflicts = new ArrayList<>();
        for (EmbeddedMetadataReader.PomDependency pd : pomDeps) {
            if (pd.artifactId() == null) continue;
            Dep match = null;
            for (Dep d : deps.values()) {
                if (!"NESTED".equals(d.type)) continue;
                boolean sameA = pd.artifactId().equalsIgnoreCase(d.a);
                boolean sameG = d.g == null || pd.groupId() == null || d.g.equals(pd.groupId());
                if (sameA && sameG) { match = d; break; }
            }
            if (match != null) {
                match.evidence += "; declared in embedded pom" + (pd.version() != null ? " (version " + pd.version() + ")" : "");
                match.scope = pd.scope();
                if (match.g == null && pd.groupId() != null) { match.g = pd.groupId(); match.confidence = CONFIRMED; match.method = "EMBEDDED_POM+NESTED"; }
                if (pd.version() != null && match.v != null && !pd.version().equals(match.v)) {
                    conflicts.add(Map.of("artifact", match.a, "type", "EMBEDDED_VS_NESTED",
                            "versions", List.of(pd.version(), match.v), "detail", "embedded pom declares " + pd.version() + " but bundled jar is " + match.v));
                    match.resolution = "CONFLICT";
                }
            } else {
                Dep d = new Dep();
                d.g = pd.groupId(); d.a = pd.artifactId(); d.v = pd.version(); d.type = "EXTERNAL"; d.scope = pd.scope();
                d.method = "EMBEDDED_POM"; d.confidence = CONFIRMED;
                d.evidence = "declared in embedded pom (scope " + pd.scope() + (pd.optional() ? ", optional" : "") + ")"
                        + (pd.version() == null ? "; version not resolvable from the embedded pom"
                           : pd.versionFrom() != null ? "; version " + pd.version() + " taken from " + pd.versionFrom() : "");
                deps.put("E|" + d.g + ":" + d.a, d);
            }
        }

        // ---- remaining external references
        Map<String, List<String>> refsByKey = new TreeMap<>();
        Map<String, KnownLibraries.Entry> entryByKey = new HashMap<>();
        for (String ref : external) {
            Optional<KnownLibraries.Entry> m = known.match(ref);
            String key;
            if (m.isPresent()) {
                key = "K|" + m.get().groupId() + ":" + (m.get().artifactId() == null ? "*" : m.get().artifactId());
                entryByKey.put(key, m.get());
            } else {
                key = "P|" + rootPackage(ref);
            }
            refsByKey.computeIfAbsent(key, k -> new ArrayList<>()).add(ref.replace('/', '.'));
        }
        for (Map.Entry<String, List<String>> e : refsByKey.entrySet()) {
            List<String> refs = e.getValue();
            String sample = String.join(", ", refs.subList(0, Math.min(3, refs.size())));
            KnownLibraries.Entry ke = entryByKey.get(e.getKey());
            if (ke != null && ke.artifactId() != null) {
                Dep existing = findGa(deps, ke.groupId(), ke.artifactId());
                if (existing != null) {
                    existing.evidence += "; " + refs.size() + " referenced classes (e.g. " + sample + ")";
                    continue;
                }
                Dep d = new Dep();
                d.g = ke.groupId(); d.a = ke.artifactId(); d.type = "EXTERNAL"; d.method = "KNOWN_CLASS_MAPPING"; d.confidence = HIGH;
                d.evidence = refs.size() + " referenced classes (e.g. " + sample + "); version unknown, must be verified";
                deps.put("K|" + d.g + ":" + d.a, d);
            } else if (ke != null) {
                Dep d = new Dep();
                d.g = ke.groupId(); d.type = "EXTERNAL"; d.method = "KNOWN_GROUP_PREFIX"; d.confidence = PROBABLE;
                d.evidence = refs.size() + " referenced classes under " + ke.prefix() + " (e.g. " + sample + "); artifact and version unknown";
                deps.put(e.getKey(), d);
            } else {
                Dep d = new Dep();
                d.type = "EXTERNAL"; d.method = "CLASS_REFERENCE"; d.confidence = UNRESOLVED;
                d.evidence = "package " + e.getKey().substring(2) + ": " + refs.size() + " referenced classes (e.g. " + sample + ") with no identifiable artifact";
                deps.put(e.getKey(), d);
            }
        }

        // ---- conflicts between bundled versions
        for (Map.Entry<String, Set<String>> e : versionsByArtifact.entrySet()) {
            if (e.getValue().size() > 1) {
                conflicts.add(Map.of("artifact", e.getKey(), "type", "NESTED_VERSIONS", "versions", new ArrayList<>(e.getValue()),
                        "detail", "multiple versions of the same artifact are bundled"));
                for (Dep d : deps.values()) if ("NESTED".equals(d.type) && d.a != null && d.a.equalsIgnoreCase(e.getKey())) d.resolution = "CONFLICT";
            }
        }

        // ---- duplicate classes
        List<Map<String, Object>> duplicates = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : dups.entrySet()) {
            if (duplicates.size() >= 100) break;
            duplicates.add(Map.of("class", e.getKey().replace('/', '.'), "jars", e.getValue()));
        }
        if (dups.size() > 100) notes.add("Duplicate classes across nested JARs: " + dups.size() + " (first 100 listed).");
        long shadowed = classOwner.keySet().stream().filter(appClasses::contains).count();
        if (shadowed > 0) notes.add(shadowed + " nested-JAR classes have the same name as application classes.");

        List<DependencyRecord> out = new ArrayList<>();
        for (Dep d : deps.values()) out.add(d.freeze());
        return new DependencyReport(out, conflicts, duplicates, new ArrayList<>(jdkModules), main, embedded, notes);
    }

    private static Dep findGa(Map<String, Dep> deps, String g, String a) {
        for (Dep d : deps.values()) if (!"JDK".equals(d.type) && a.equalsIgnoreCase(d.a) && (d.g == null || d.g.equals(g))) return d;
        return null;
    }

    private static String rootPackage(String internalName) {
        String[] seg = internalName.split("/");
        int n = Math.max(1, Math.min(3, seg.length - 1));
        return String.join(".", Arrays.copyOfRange(seg, 0, n));
    }

    private static EmbeddedCoordinates pickMain(List<EmbeddedCoordinates> all, String jarFileName) {
        if (all.isEmpty()) return null;
        String stem = jarFileName.replaceAll("(?i)\\.jar$", "");
        for (EmbeddedCoordinates c : all) if (stem.startsWith(c.artifactId())) return c;
        return all.get(0);
    }
}
