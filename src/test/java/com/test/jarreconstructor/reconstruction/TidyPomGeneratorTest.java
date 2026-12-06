package com.test.jarreconstructor.reconstruction;

import static com.test.jarreconstructor.reconstruction.pom.TidyPomGenerator.*;
import static org.junit.jupiter.api.Assertions.*;

import com.test.jarreconstructor.dependency.model.DependencyRecord;
import com.test.jarreconstructor.reconstruction.pom.ManagedVersions;
import com.test.jarreconstructor.reconstruction.pom.PomGenerator;
import com.test.jarreconstructor.reconstruction.pom.StarterRules;
import com.test.jarreconstructor.reconstruction.pom.TidyPomGenerator;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

class TidyPomGeneratorTest {
    private final PomGenerator.Coordinates coords = new PomGenerator.Coordinates("com.acme", "sample-service", "0.1.0");
    private final PomGenerator.Boot boot = new PomGenerator.Boot("3.3.4", "com.acme.Application");
    private final StarterRules rules = StarterRules.defaults();

    // ---- fixtures

    /** A real Spring Boot 3.3.4 fat JAR's dependency list (application coordinates removed). */
    private static List<DependencyRecord> sample() throws Exception {
        List<DependencyRecord> out = new ArrayList<>();
        try (InputStream in = TidyPomGeneratorTest.class.getResourceAsStream("/tidy/boot-sample-deps.csv")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] p = line.split("\\|", -1);
                out.add(new DependencyRecord(blank(p[0]), blank(p[1]), blank(p[2]), p[7], p[5], p[4], p[6], p[8], p[3]));
            }
        }
        return out;
    }

    private static String blank(String s) { return s.isEmpty() ? null : s; }

    private static DependencyRecord dep(String g, String a, String v, String scope, String conf) {
        return new DependencyRecord(g, a, v, "EXTERNAL", "FILE_NAME", conf, "RESOLVED", "evidence", scope);
    }

    /** A fake Boot parent and BOM in a temporary repository that manage what the list needs, with optional deviations. */
    private ManagedVersions bom(List<DependencyRecord> deps, Map<String, String> override, Set<String> unmanaged) throws Exception {
        Path repo = Files.createTempDirectory("repo");
        StringBuilder mgmt = new StringBuilder("<dependencyManagement><dependencies>");
        for (DependencyRecord d : deps) {
            if (d.isJdk() || !d.hasCoordinates() || unmanaged.contains(d.ga())) continue;
            mgmt.append(ManagedVersionsTest.dep(d.groupId(), d.artifactId(), override.getOrDefault(d.ga(), d.version())));
        }
        for (StarterRules.Rule r : rules.rules()) {
            if (r.kind() != StarterRules.Kind.STARTER) continue;
            String[] p = r.emits().split(":");
            mgmt.append(ManagedVersionsTest.dep(p[0], p[1], "3.3.4"));
        }
        mgmt.append("</dependencies></dependencyManagement>");
        ManagedVersionsTest.pom(repo, "org.springframework.boot", "spring-boot-dependencies", "3.3.4",
                "<groupId>org.springframework.boot</groupId><artifactId>spring-boot-dependencies</artifactId><version>3.3.4</version>" + mgmt);
        ManagedVersionsTest.pom(repo, "org.springframework.boot", "spring-boot-starter-parent", "3.3.4",
                "<parent><groupId>org.springframework.boot</groupId><artifactId>spring-boot-dependencies</artifactId><version>3.3.4</version></parent><artifactId>spring-boot-starter-parent</artifactId>");
        ManagedVersions m = ManagedVersions.load(repo, "org.springframework.boot", "spring-boot-starter-parent", "3.3.4");
        assertTrue(m.available());
        return m;
    }

    private Result consolidated(List<DependencyRecord> deps) throws Exception {
        return generate(coords, 21, "3.13.0", boot, deps, bom(deps, Map.of(), Set.of()), rules);
    }

    private static Element parse(String xml) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))).getDocumentElement();
    }

    private static Element child(Element e, String tag) {
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element c && c.getTagName().equals(tag)) return c;
        return null;
    }

    private static String text(Element e, String tag) { Element c = child(e, tag); return c == null ? null : c.getTextContent().trim(); }

    /** group:artifact -> version (null when omitted) of the active dependencies of the written pom. */
    private static Map<String, String> listed(String xml) throws Exception {
        Map<String, String> out = new LinkedHashMap<>();
        Element deps = child(parse(xml), "dependencies");
        for (Node n = deps.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element d && d.getTagName().equals("dependency")) out.put(text(d, "groupId") + ":" + text(d, "artifactId"), text(d, "version"));
        return out;
    }

    private static Entry entry(Result r, String ga) {
        return r.accounting().stream().filter(e -> e.dependency().equals(ga)).findFirst().orElseThrow(() -> new AssertionError("not accounted: " + ga));
    }

    // ---- the real sample

    @Test void sampleIsConsolidatedAndEveryEntryIsAccountedFor() throws Exception {
        List<DependencyRecord> deps = sample();
        Result r = consolidated(deps);
        assertEquals(CONSOLIDATED, r.mode());
        assertEquals(deps.stream().filter(d -> !d.isJdk()).count(), r.accounting().size());
        Map<String, String> listed = listed(r.xml());
        assertTrue(listed.size() < 25, "listed " + listed.size() + ": " + listed.keySet());
        for (String starter : List.of("spring-boot-starter-web", "spring-boot-starter-data-jpa", "spring-boot-starter-validation",
                "spring-boot-starter-oauth2-resource-server", "spring-boot-starter-actuator"))
            assertTrue(listed.containsKey("org.springframework.boot:" + starter), starter);
        for (String lib : List.of("io.micrometer:micrometer-registry-prometheus", "io.micrometer:micrometer-tracing-bridge-otel", "io.opentelemetry:opentelemetry-exporter-otlp"))
            assertTrue(listed.containsKey(lib), lib);
        assertFalse(listed.containsKey("org.springframework.boot:spring-boot-starter-security"), "subsumed by the OAuth2 starter");
        for (Entry e : r.accounting()) {
            switch (e.disposition()) {
                case COVERED -> assertFalse(listed.containsKey(e.dependency()), e.dependency() + " is covered but listed");
                case KEPT -> assertTrue(listed.containsKey(e.dependency()), e.dependency() + " is kept but not listed");
                default -> { }
            }
        }
        assertEquals(EXCLUDED, entry(r, "org.springframework.boot:spring-boot-jarmode-tools").disposition());
        assertFalse(listed.containsKey("org.springframework.boot:spring-boot-jarmode-tools"));
    }

    @Test void sampleVersionsNeverChangeSilently() throws Exception {
        List<DependencyRecord> deps = sample();
        ManagedVersions m = bom(deps, Map.of(), Set.of());
        Result r = generate(coords, 21, "3.13.0", boot, deps, m, rules);
        Map<String, String> listed = listed(r.xml());
        for (DependencyRecord d : deps) {
            if (d.isJdk() || !d.hasCoordinates() || d.ga().equals("org.springframework.boot:spring-boot-jarmode-tools")) continue;
            Entry e = entry(r, d.ga());
            if (COVERED.equals(e.disposition())) assertEquals(d.version(), m.versionOf(d.groupId(), d.artifactId()).orElse(null), d.ga());
            if (KEPT.equals(e.disposition())) {
                String shown = listed.get(d.ga());
                if (shown != null && !shown.startsWith("${")) assertEquals(d.version(), shown, d.ga());
                if (shown == null) assertEquals(d.version(), m.versionOf(d.groupId(), d.artifactId()).orElse(null), d.ga());
            }
        }
    }

    @Test void sampleTodoEntriesStayVisibleAndAreCounted() throws Exception {
        Result r = consolidated(sample());
        assertEquals(15, r.accounting().stream().filter(e -> TODO.equals(e.disposition())).count());
        assertTrue(r.xml().contains("TODO: not turned into dependencies"));
        assertTrue(r.xml().contains("5 x (CONFIRMED, EMBEDDED_POM, UNRESOLVED_VERSION)"), "identical lines are counted");
        parse(r.xml());
    }

    @Test void sampleOutputIsWellFormedAndDeterministic() throws Exception {
        List<DependencyRecord> deps = sample();
        ManagedVersions m = bom(deps, Map.of(), Set.of());
        String a = generate(coords, 21, "3.13.0", boot, deps, m, rules).xml();
        List<DependencyRecord> shuffled = new ArrayList<>(deps);
        java.util.Collections.reverse(shuffled);
        String b = generate(coords, 21, "3.13.0", boot, shuffled, m, rules).xml();
        assertEquals(a, b);
        Element root = parse(a);
        assertEquals("sample-service", text(root, "artifactId"));
        assertEquals("21", text(child(root, "properties"), "java.version"));
        assertTrue(a.contains("<mainClass>com.acme.Application</mainClass>"));
        assertFalse(a.contains("maven-compiler-plugin"), "the parent supplies the compiler plugin");
    }

    // ---- the safety rules

    @Test void aDifferentManagedVersionKeepsTheEntryWithItsVersion() throws Exception {
        List<DependencyRecord> deps = sample();
        Result r = generate(coords, 21, "3.13.0", boot, deps, bom(deps, Map.of("com.fasterxml.jackson.core:jackson-databind", "2.16.0"), Set.of()), rules);
        Entry e = entry(r, "com.fasterxml.jackson.core:jackson-databind");
        assertEquals(KEPT, e.disposition());
        assertTrue(e.detail().contains("2.16.0"));
        assertEquals("2.17.2", listed(r.xml()).get("com.fasterxml.jackson.core:jackson-databind"));
    }

    @Test void anEntryTheParentDoesNotManageIsKeptWithItsVersion() throws Exception {
        List<DependencyRecord> deps = sample();
        Result r = generate(coords, 21, "3.13.0", boot, deps, bom(deps, Map.of(), Set.of("io.opentelemetry:opentelemetry-sdk-logs")), rules);
        assertEquals(KEPT, entry(r, "io.opentelemetry:opentelemetry-sdk-logs").disposition());
        assertEquals("1.37.0", listed(r.xml()).get("io.opentelemetry:opentelemetry-sdk-logs"));
    }

    @Test void aNonCompileScopeIsNeverCovered() throws Exception {
        List<DependencyRecord> deps = new ArrayList<>(sample());
        deps.removeIf(d -> "jakarta.annotation-api".equals(d.artifactId()));
        deps.add(dep("jakarta.annotation", "jakarta.annotation-api", "2.1.1", "runtime", "CONFIRMED"));
        Result r = generate(coords, 21, "3.13.0", boot, deps, bom(deps, Map.of(), Set.of()), rules);
        assertEquals(KEPT, entry(r, "jakarta.annotation:jakarta.annotation-api").disposition());
        assertTrue(r.xml().contains("<scope>runtime</scope>"));
    }

    @Test void runtimeScopeOfKeptEntriesIsKept() throws Exception {
        Result r = consolidated(sample());
        assertEquals(KEPT, entry(r, "org.postgresql:postgresql").disposition());
        assertTrue(r.xml().contains("<scope>runtime</scope>"));
        assertNull(listed(r.xml()).get("org.postgresql:postgresql"), "the managed version is supplied by the parent");
    }

    @Test void libraryOnlyAppsAreNotConsolidatedWithoutEvidence() throws Exception {
        List<DependencyRecord> deps = List.of(dep("org.springframework.boot", "spring-boot", "3.3.4", "compile", "HIGH"),
                dep("org.acme", "extra", "1.0", "compile", "HIGH"));
        Result r = generate(coords, 21, "3.13.0", boot, deps, bom(deps, Map.of(), Set.of()), rules);
        assertEquals(2, listed(r.xml()).size(), "no starter is selected from spring-boot alone");
        assertEquals(KEPT, entry(r, "org.springframework.boot:spring-boot").disposition());
    }

    // ---- fallbacks

    @Test void withoutTheBomOnlyTheLayoutChanges() throws Exception {
        List<DependencyRecord> deps = sample();
        Result r = generate(coords, 21, "3.13.0", boot, deps, ManagedVersions.none("The Boot parent is not in the repository"), rules);
        assertEquals(LAYOUT_ONLY, r.mode());
        assertTrue(r.xml().contains("not in the approved repository"));
        Map<String, String> listed = listed(r.xml());
        for (Entry e : r.accounting()) {
            assertTrue(KEPT.equals(e.disposition()) || TODO.equals(e.disposition()) || EXCLUDED.equals(e.disposition()), e.dependency() + " " + e.disposition());
        }
        for (DependencyRecord d : deps) {
            if (d.isJdk() || !d.hasCoordinates() || d.ga().endsWith("jarmode-tools")) continue;
            String shown = listed.get(d.ga());
            assertNotNull(shown, d.ga());
            if (!shown.startsWith("${")) assertEquals(d.version(), shown, d.ga());
        }
        String ga = r.xml();
        int confirmed = ga.indexOf("Confirmed or high confidence"), check = ga.indexOf("Needs checking");
        assertTrue(confirmed > 0 && check > confirmed);
        parse(r.xml());
    }

    @Test void withoutABootParentItKeepsTheCompilerPluginAndRelease() throws Exception {
        List<DependencyRecord> deps = List.of(dep("org.acme", "b", "1.0", "compile", "HIGH"), dep("org.acme", "a", "2.0", "compile", "PROBABLE"));
        Result r = generate(coords, 17, "3.13.0", null, deps, ManagedVersions.none("x"), rules);
        assertEquals(LAYOUT_ONLY, r.mode());
        String xml = r.xml();
        assertFalse(xml.contains("<parent>"));
        assertTrue(xml.contains("<maven.compiler.release>17</maven.compiler.release>"));
        assertTrue(xml.contains("<artifactId>maven-compiler-plugin</artifactId>"));
        assertTrue(xml.contains("<version>3.13.0</version>"));
        assertTrue(xml.contains("no Spring Boot parent"));
        assertTrue(xml.indexOf("<artifactId>b</artifactId>") < xml.indexOf("<artifactId>a</artifactId>"), "confirmed or high first, then needs checking");
    }

    @Test void aBootAppWithoutAVersionGetsNoParent() throws Exception {
        List<DependencyRecord> deps = List.of(dep("org.acme", "a", "1.0", "compile", "HIGH"));
        Result r = generate(coords, 21, "3.13.0", new PomGenerator.Boot(null, "com.acme.App"), deps, ManagedVersions.none("x"), rules);
        assertFalse(r.xml().contains("<parent>"));
        assertFalse(r.xml().contains("spring-boot-maven-plugin"));
    }

    @Test void sharedVersionsBecomePrefixedProperties() throws Exception {
        List<DependencyRecord> deps = List.of(dep("org.big", "a", "1.2", "compile", "HIGH"), dep("org.big", "b", "1.2", "compile", "HIGH"),
                dep("org.big", "c", "1.2", "compile", "HIGH"), dep("org.big", "d", "9.9", "compile", "HIGH"), dep("org.other", "e", "1.2", "compile", "HIGH"));
        Result r = generate(coords, 21, "3.13.0", null, deps, ManagedVersions.none("x"), rules);
        assertTrue(r.xml().contains("<tidy.big.version>1.2</tidy.big.version>"));
        Map<String, String> listed = listed(r.xml());
        assertEquals("${tidy.big.version}", listed.get("org.big:a"));
        assertEquals("9.9", listed.get("org.big:d"));
        assertEquals("1.2", listed.get("org.other:e"));
    }

    // ---- accounting, escaping, edge cases

    @Test void duplicatesAndConflictsAreAccountedAndOnlyOneEntryIsListed() throws Exception {
        List<DependencyRecord> deps = List.of(dep("org.acme", "a", "1.0", "compile", "HIGH"), dep("org.acme", "a", "1.0", "compile", "HIGH"),
                dep("org.acme", "b", "1.0", "compile", "HIGH"), dep("org.acme", "b", "2.0", "compile", "HIGH"));
        Result r = generate(coords, 21, "3.13.0", null, deps, ManagedVersions.none("x"), rules);
        assertEquals(4, r.accounting().size());
        assertEquals(1, r.accounting().stream().filter(e -> DUPLICATE.equals(e.disposition())).count());
        assertEquals(1, r.accounting().stream().filter(e -> CONFLICT.equals(e.disposition())).count());
        assertEquals(2, listed(r.xml()).size());
        assertTrue(r.xml().contains("CONFLICT: org.acme:b is also listed with version 2.0"));
    }

    @Test void jdkEntriesAreNotListedOrCounted() throws Exception {
        DependencyRecord jdk = new DependencyRecord("java.base", "java.base", null, "JDK", "JDEPS", "CONFIRMED", "NOT_APPLICABLE", "jdeps", "compile");
        Result r = generate(coords, 21, "3.13.0", null, List.of(jdk, dep("org.acme", "a", "1.0", "compile", "HIGH")), ManagedVersions.none("x"), rules);
        assertEquals(1, r.accounting().size());
        assertFalse(r.xml().contains("java.base"));
    }

    @Test void hostileValuesAreEscapedAndCannotCloseAComment() throws Exception {
        DependencyRecord odd = new DependencyRecord("org.a&b", "x<y", "1", "EXTERNAL", "m--x", "HIGH", "RESOLVED", "e", "compile");
        DependencyRecord todo = new DependencyRecord(null, null, null, "EXTERNAL", "FILE_NAME", "PROBABLE", "UNRESOLVED_COORDINATES", "evil --> <script>alert(1)</script>\nnext line", "compile");
        Result r = generate(new PomGenerator.Coordinates("g&h", "a<b", "1"), 21, "3.13.0", null, List.of(odd, todo), ManagedVersions.none("why --> <b>"), rules);
        String xml = r.xml();
        assertTrue(xml.contains("org.a&amp;b"));
        assertTrue(xml.contains("x&lt;y"));
        assertFalse(xml.contains("<script>"));
        parse(xml);
    }

    @Test void todoEntriesNameTheArtifactAndHintWhatMightBringThem() throws Exception {
        List<DependencyRecord> deps = new ArrayList<>(sample());
        deps.add(new DependencyRecord(null, "okio-jvm", null, "NESTED", "FILENAME_ONLY", "PROBABLE", "UNRESOLVED_COORDINATES", "bundled BOOT-INF/lib/okio-jvm-3.6.0.jar", "compile"));
        Result r = consolidated(deps);
        assertTrue(r.xml().contains("?:okio-jvm"));
        assertTrue(r.xml().contains("[may be brought by opentelemetry-exporter-otlp]"));
        assertEquals(TODO, entry(r, "?:okio-jvm").disposition());
    }

    @Test void emptyInputGivesAValidPom() throws Exception {
        Result r = generate(coords, 21, "3.13.0", boot, List.of(), bom(List.of(), Map.of(), Set.of()), rules);
        assertEquals(0, r.accounting().size());
        assertTrue(listed(r.xml()).isEmpty());
        parse(r.xml());
    }

    @Test void summaryCountsMatchTheAccounting() throws Exception {
        Result r = consolidated(sample());
        Map<String, Object> s = r.summary();
        assertEquals(CONSOLIDATED, s.get("mode"));
        assertEquals(r.accounting().size(), s.get("dependencies"));
        @SuppressWarnings("unchecked") Map<String, Integer> counts = (Map<String, Integer>) s.get("counts");
        int sum = 0;
        for (int n : counts.values()) sum += n;
        assertEquals(r.accounting().size(), sum);
        assertEquals(15, counts.get(TODO));
    }
}
