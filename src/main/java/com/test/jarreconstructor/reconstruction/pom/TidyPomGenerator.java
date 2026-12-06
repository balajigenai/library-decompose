package com.test.jarreconstructor.reconstruction.pom;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.test.jarreconstructor.dependency.model.DependencyRecord;
import com.test.jarreconstructor.reconstruction.pom.StarterRules.Kind;
import com.test.jarreconstructor.reconstruction.pom.StarterRules.Rule;

/**
 * Builds {@code pom-tidy.xml}, a shorter proposal next to the shipped pom for team verification. Built from the same
 * dependency list. Rules that keep it honest:
 * <ul>
 *   <li>A dependency is left out, or has its version omitted, only when the version managed by the parent in the approved
 *       repository is known and equal to the generated version. Otherwise it is kept with its version.</li>
 *   <li>Every non-JDK dependency is accounted for exactly once (kept, covered by a named starter or library, TODO,
 *       conflict, duplicate or excluded).</li>
 *   <li>Without a Boot parent, or when the parent's BOM is not in the repository, nothing is replaced: only the layout changes.</li>
 * </ul>
 * Plain code, no Spring and no file access, so it can be tested directly.
 */
public final class TidyPomGenerator {
    private TidyPomGenerator() {}

    public static final String FILE = "pom-tidy.xml";
    public static final String KEPT = "KEPT", COVERED = "COVERED", TODO = "TODO", EXCLUDED = "EXCLUDED", DUPLICATE = "DUPLICATE", CONFLICT = "CONFLICT";
    public static final String CONSOLIDATED = "CONSOLIDATED", LAYOUT_ONLY = "LAYOUT_ONLY";
    private static final int MIN_SHARED_VERSION = 3;
    /** Added to BOOT-INF/lib by the Boot repackage step; not an application dependency (listing it fails the build with "Duplicate library"). */
    private static final Set<String> NEVER_LISTED = PomGenerator.REPACKAGE_ADDED;

    /** Where one dependency of the shipped pom went. {@code detail} names the starter, the managed version or the reason. */
    public record Entry(String dependency, String version, String scope, String disposition, String detail) {}

    public record Result(String xml, String mode, List<Entry> accounting, List<String> notes) {
        public Map<String, Object> summary() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("file", FILE);
            m.put("mode", mode);
            Map<String, Integer> counts = new TreeMap<>();
            for (Entry e : accounting) counts.merge(e.disposition(), 1, Integer::sum);
            m.put("dependencies", accounting.size());
            m.put("counts", counts);
            m.put("notes", notes);
            List<Map<String, Object>> list = new ArrayList<>();
            for (Entry e : accounting) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("dependency", e.dependency()); x.put("version", e.version()); x.put("scope", e.scope());
                x.put("disposition", e.disposition()); x.put("detail", e.detail());
                list.add(x);
            }
            m.put("entries", list);
            return m;
        }
    }

    private record Item(DependencyRecord d, String version, String note) {}

    public static Result generate(PomGenerator.Coordinates c, int release, String compilerVersion, PomGenerator.Boot boot,
                                  List<DependencyRecord> deps, ManagedVersions managed, StarterRules rules) {
        boolean parent = boot != null && boot.version() != null;
        boolean consolidate = parent && managed != null && managed.available() && rules != null && !rules.isEmpty();
        List<String> notes = new ArrayList<>();
        if (managed != null) notes.addAll(managed.notes());
        String layoutReason = null;
        if (!parent) layoutReason = "the application has no Spring Boot parent";
        else if (managed == null || !managed.available()) layoutReason = "the Boot parent pom or its BOM is not in the approved repository";
        else if (rules == null || rules.isEmpty()) layoutReason = "no starter rules are available";

        // ---- partition and account
        List<Entry> acc = new ArrayList<>();
        List<DependencyRecord> named = new ArrayList<>(), todo = new ArrayList<>();
        for (DependencyRecord d : deps) {
            if (d.isJdk()) continue;
            (d.hasCoordinates() ? named : todo).add(d);
        }
        named.sort(Comparator.comparing(DependencyRecord::ga).thenComparing(DependencyRecord::version));
        Map<String, DependencyRecord> present = new LinkedHashMap<>();
        List<String> conflictNotes = new ArrayList<>();
        for (DependencyRecord d : named) {
            String ga = d.ga();
            if (parent && NEVER_LISTED.contains(ga)) {
                acc.add(new Entry(ga, d.version(), d.scope(), EXCLUDED, "added by the Boot repackage step, not a project dependency"));
            } else if (!present.containsKey(ga)) {
                present.put(ga, d);
            } else if (present.get(ga).version().equals(d.version())) {
                acc.add(new Entry(ga, d.version(), d.scope(), DUPLICATE, "listed more than once with the same version"));
            } else {
                acc.add(new Entry(ga, d.version(), d.scope(), CONFLICT, "also listed with version " + present.get(ga).version() + ", which is kept"));
                conflictNotes.add("CONFLICT: " + ga + " is also listed with version " + d.version() + "; kept " + present.get(ga).version());
            }
        }

        // ---- choose starters and libraries
        Rule base = consolidate ? rules.base().orElse(null) : null;
        List<Rule> chosen = consolidate ? choose(rules, base, present.keySet()) : List.of();

        // ---- decide each primary entry
        List<Item> kept = new ArrayList<>();
        Map<String, List<String>> broughtBy = new LinkedHashMap<>();
        Set<String> emitted = new HashSet<>();
        for (Rule r : chosen) emitted.add(r.emits());
        for (DependencyRecord d : present.values()) {
            String ga = d.ga();
            String scope = d.scope() == null ? "compile" : d.scope();
            String managedVersion = consolidate ? managed.versionOf(d.groupId(), d.artifactId()).orElse(null) : null;
            Rule by = consolidate && !emitted.contains(ga) && "compile".equals(scope) ? coveringRule(chosen, base, ga) : null;
            String version = d.version();
            String note = null;
            if (by != null && version.equals(managedVersion)) {
                acc.add(new Entry(ga, version, d.scope(), COVERED, by.emits()));
                broughtBy.computeIfAbsent(by.emits(), k -> new ArrayList<>()).add(d.artifactId());
                continue;
            }
            if (consolidate) {
                if (managedVersion == null) note = by != null ? "kept: not managed by the parent, so not proven to match what " + simple(by.emits()) + " brings" : "not managed by the parent";
                else if (!managedVersion.equals(version)) note = "differs from the parent-managed version " + managedVersion;
                else version = null;      // managed and equal: the parent supplies it
            }
            acc.add(new Entry(ga, d.version(), d.scope(), KEPT, note == null ? (version == null ? "version managed by the parent" : "") : note));
            kept.add(new Item(d, version, note));
        }

        // ---- the TODO block
        Map<String, Integer> todoLines = new TreeMap<>();
        for (DependencyRecord d : todo) {
            String name = d.artifactId() != null ? (d.groupId() == null ? "?" : d.groupId()) + ":" + d.artifactId() : null;
            StringBuilder line = new StringBuilder("(").append(d.confidence()).append(", ").append(d.method()).append(", ").append(d.resolution()).append(")");
            if (name != null) line.append(' ').append(name).append(d.version() != null ? ":" + d.version() : "");
            line.append(": ").append(d.evidence());
            if (consolidate && d.artifactId() != null) {
                for (Rule r : chosen)
                    if (brings(r, base, d.artifactId())) { line.append(" [may be brought by ").append(simple(r.emits())).append(']'); break; }
            }
            todoLines.merge(oneLine(line.toString()), 1, Integer::sum);
            acc.add(new Entry(name == null ? "(unnamed)" : name, d.version(), d.scope(), TODO, oneLine(String.valueOf(d.evidence()))));
        }

        // ---- shared versions become properties (prefixed so the parent's own properties are never overridden)
        Map<String, String> versionProps = new LinkedHashMap<>();     // property name -> version
        Map<Item, String> propFor = new HashMap<>();
        Map<String, List<Item>> byGroupVersion = new TreeMap<>();
        for (Item it : kept) if (it.version() != null) byGroupVersion.computeIfAbsent(it.d().groupId() + "\u0000" + it.version(), k -> new ArrayList<>()).add(it);
        for (Map.Entry<String, List<Item>> e : byGroupVersion.entrySet()) {
            if (e.getValue().size() < MIN_SHARED_VERSION) continue;
            String group = e.getValue().get(0).d().groupId();
            String seg = group.substring(group.lastIndexOf('.') + 1).toLowerCase().replaceAll("[^a-z0-9-]", "");
            if (seg.isEmpty()) seg = "group";
            String name = "tidy." + seg + ".version";
            for (int n = 2; versionProps.containsKey(name); n++) name = "tidy." + seg + n + ".version";
            versionProps.put(name, e.getValue().get(0).version());
            for (Item it : e.getValue()) propFor.put(it, name);
        }

        // ---- write the pom
        String mode = consolidate ? CONSOLIDATED : LAYOUT_ONLY;
        long nonJdk = acc.size();
        long covered = acc.stream().filter(e -> COVERED.equals(e.disposition())).count();
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        s.append("<!--\n");
        s.append("  PROPOSED tidy pom, for team verification. Built from the same dependency list as pom.xml.\n");
        s.append("  pom.xml is the baseline the platform builds and validates. This file is NOT built or validated by the platform.\n");
        s.append("  Mode: ").append(consolidate ? "consolidated (starters and libraries instead of one entry per library)"
                : "layout only (" + layoutReason + "; no dependency is replaced)").append('\n');
        s.append("  The dependency list behind pom.xml has ").append(nonJdk).append(" non-JDK entries (").append(todo.size())
                .append(" without coordinates, shown as TODO comments); this file lists ")
                .append(kept.size() + chosen.stream().filter(r -> r.kind() == Kind.STARTER).count()).append(" dependencies");
        if (covered > 0) s.append(" and covers ").append(covered).append(" more through the starters and libraries named below");
        s.append(".\n");
        if (consolidate) {
            s.append("  Inferred, not proven: which starters the original author declared. They are deduced from the libraries found in the JAR,\n");
            s.append("  using a table kept by hand. A version is left out only when the Boot parent in the approved repository manages the same version.\n");
        }
        s.append("  Verify before use:\n");
        s.append("    1. mvn -o dependency:tree for pom.xml and for this file (mvn -o -f ").append(FILE).append(" dependency:tree); compare artifacts and versions.\n");
        s.append("    2. mvn -B package with this file, start the application and compare it with the original.\n");
        s.append("    3. The original pom inside the JAR (META-INF/maven/.../pom.xml) is the authority where it differs.\n");
        s.append("    4. This file needs the starter poms in the approved local repository to build offline; pom.xml does not.\n");
        for (String n : notes) s.append("  Note: ").append(c1(n)).append('\n');
        s.append("-->\n");
        s.append("<project xmlns=\"http://maven.apache.org/POM/4.0.0\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n");
        s.append("         xsi:schemaLocation=\"http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd\">\n");
        s.append("  <modelVersion>4.0.0</modelVersion>\n\n");
        if (parent) {
            s.append("  <parent>\n    <groupId>org.springframework.boot</groupId>\n    <artifactId>spring-boot-starter-parent</artifactId>\n");
            s.append("    <version>").append(x(boot.version())).append("</version>\n    <relativePath/>\n  </parent>\n\n");
        }
        s.append("  <groupId>").append(x(c.groupId())).append("</groupId>\n  <artifactId>").append(x(c.artifactId()))
                .append("</artifactId>\n  <version>").append(x(c.version())).append("</version>\n  <packaging>jar</packaging>\n\n");
        s.append("  <properties>\n");
        if (parent) s.append("    <!-- the parent sets the encoding and the compiler release from java.version -->\n    <java.version>").append(release).append("</java.version>\n");
        else s.append("    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>\n    <maven.compiler.release>").append(release).append("</maven.compiler.release>\n");
        if (!versionProps.isEmpty()) {
            s.append("    <!-- shared versions; prefixed with tidy. so no property of the parent is overridden -->\n");
            versionProps.forEach((k, v) -> s.append("    <").append(k).append('>').append(x(v)).append("</").append(k).append(">\n"));
        }
        s.append("  </properties>\n\n  <dependencies>\n");

        if (consolidate) {
            s.append("\n    <!-- ===== Starters and libraries selected from what the JAR contains (inferred) ===== -->\n");
            for (Rule r : chosen) {
                List<String> brings = broughtBy.getOrDefault(r.emits(), List.of()).stream().sorted().toList();
                if (!brings.isEmpty()) s.append(wrap("brings: " + String.join(", ", brings), "    "));
                String[] p = r.emits().split(":");
                DependencyRecord own = present.get(r.emits());
                if (own != null) {
                    Item it = kept.stream().filter(k -> k.d() == own).findFirst().orElse(null);
                    if (it != null) { appendDep(s, it, propFor); kept.remove(it); }
                } else {
                    String v = managed.versionOf(p[0], p[1]).orElse(boot.version());
                    boolean managedHere = managed.versionOf(p[0], p[1]).isPresent();
                    s.append("    <dependency>\n      <groupId>").append(x(p[0])).append("</groupId>\n      <artifactId>").append(x(p[1])).append("</artifactId>\n");
                    if (!managedHere) s.append("      <version>").append(x(v)).append("</version>\n");
                    s.append("    </dependency>\n");
                }
            }
            if (!kept.isEmpty()) s.append("\n    <!-- ===== Kept as listed in pom.xml ===== -->\n");
            for (Item it : kept) appendDep(s, it, propFor);
        } else {
            List<Item> sure = new ArrayList<>(), check = new ArrayList<>();
            for (Item it : kept) (DependencyRecord.CONFIRMED.equals(it.d().confidence()) || DependencyRecord.HIGH.equals(it.d().confidence()) ? sure : check).add(it);
            if (!sure.isEmpty()) s.append("\n    <!-- ===== Confirmed or high confidence ===== -->\n");
            for (Item it : sure) appendDep(s, it, propFor);
            if (!check.isEmpty()) s.append("\n    <!-- ===== Needs checking: probable or lower confidence ===== -->\n");
            for (Item it : check) appendDep(s, it, propFor);
        }
        if (!todoLines.isEmpty() || !conflictNotes.isEmpty()) {
            s.append("\n    <!-- ===== TODO: not turned into dependencies ===== -->\n");
            for (Map.Entry<String, Integer> e : todoLines.entrySet())
                s.append("    <!-- TODO ").append(e.getValue() > 1 ? e.getValue() + " x " : "").append(c1(e.getKey())).append(" -->\n");
            for (String n : conflictNotes) s.append("    <!-- ").append(c1(n)).append(" -->\n");
        }
        s.append("  </dependencies>\n\n  <build>\n    <plugins>\n");
        if (parent) {
            s.append("      <!-- version, repackage and the compiler release come from the parent -->\n");
            s.append("      <plugin>\n        <groupId>org.springframework.boot</groupId>\n        <artifactId>spring-boot-maven-plugin</artifactId>\n");
            if (boot.startClass() != null) s.append("        <configuration>\n          <mainClass>").append(x(boot.startClass())).append("</mainClass>\n        </configuration>\n");
            s.append("      </plugin>\n");
        } else {
            s.append("      <plugin>\n        <groupId>org.apache.maven.plugins</groupId>\n        <artifactId>maven-compiler-plugin</artifactId>\n");
            s.append("        <version>").append(x(compilerVersion)).append("</version>\n        <configuration>\n          <release>${maven.compiler.release}</release>\n        </configuration>\n      </plugin>\n");
        }
        s.append("    </plugins>\n  </build>\n</project>\n");
        return new Result(s.toString(), mode, List.copyOf(acc), List.copyOf(notes));
    }

    // ---- rule selection

    private static Set<String> eff(Rule r, Rule base) {
        Set<String> s = new HashSet<>(r.covers());
        if (r.kind() == Kind.STARTER && base != null) s.addAll(base.covers());
        return s;
    }

    /** Biggest first; a candidate whose required artifacts are already covered by a chosen one is dropped. */
    private static List<Rule> choose(StarterRules rules, Rule base, Set<String> present) {
        List<Rule> candidates = new ArrayList<>();
        for (Rule r : rules.rules()) if (r.kind() != Kind.BASE && present.containsAll(r.requires())) candidates.add(r);
        List<Rule> bySize = new ArrayList<>(candidates);
        bySize.sort(Comparator.comparingInt((Rule r) -> -eff(r, base).size()));
        List<Rule> kept = new ArrayList<>();
        Set<String> have = new HashSet<>();
        for (Rule r : bySize) {
            if (have.containsAll(r.requires())) continue;
            kept.add(r);
            have.addAll(eff(r, base));
            have.add(r.emits());
        }
        kept.sort(Comparator.comparingInt(candidates::indexOf));
        return kept;
    }

    private static Rule coveringRule(List<Rule> chosen, Rule base, String ga) {
        for (Rule r : chosen) if (eff(r, base).contains(ga)) return r;
        return null;
    }

    private static boolean brings(Rule r, Rule base, String artifactId) {
        for (String ga : eff(r, base)) if (ga.endsWith(":" + artifactId)) return true;
        return false;
    }

    // ---- writing helpers

    private static void appendDep(StringBuilder s, Item it, Map<Item, String> propFor) {
        DependencyRecord d = it.d();
        String why = d.confidence() + ", " + d.method() + ", " + d.resolution() + (it.note() == null ? "" : "; " + it.note());
        s.append("    <!-- ").append(c1(why)).append(" -->\n    <dependency>\n");
        s.append("      <groupId>").append(x(d.groupId())).append("</groupId>\n      <artifactId>").append(x(d.artifactId())).append("</artifactId>\n");
        if (it.version() != null) {
            String p = propFor.get(it);
            s.append("      <version>").append(p != null ? "${" + p + "}" : x(it.version())).append("</version>\n");
        }
        if (d.scope() != null && !"compile".equals(d.scope())) s.append("      <scope>").append(x(d.scope())).append("</scope>\n");
        s.append("    </dependency>\n");
    }

    /** A comment that wraps at about 110 columns. */
    private static String wrap(String text, String indent) {
        StringBuilder out = new StringBuilder(indent).append("<!--");
        StringBuilder line = new StringBuilder();
        for (String w : c1(text).split(" ")) {
            if (line.length() + w.length() + 1 > 100) { out.append(' ').append(line).append('\n').append(indent).append("   "); line.setLength(0); }
            if (line.length() > 0) line.append(' ');
            line.append(w);
        }
        return out.append(' ').append(line).append(" -->\n").toString();
    }

    private static String simple(String ga) { return ga.substring(ga.indexOf(':') + 1); }
    private static String oneLine(String s) { return s.replaceAll("\\s+", " ").trim(); }
    /** Safe inside an XML comment: no double hyphen, no line break, no comment end. */
    private static String c1(String s) { return oneLine(String.valueOf(s)).replace("--", "- -").replace("<", "(").replace(">", ")"); }
    private static String x(String v) { return String.valueOf(v).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
}
