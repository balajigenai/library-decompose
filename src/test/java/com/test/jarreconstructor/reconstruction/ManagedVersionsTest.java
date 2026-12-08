package com.test.jarreconstructor.reconstruction;

import static org.junit.jupiter.api.Assertions.*;

import com.test.jarreconstructor.reconstruction.pom.ManagedVersions;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ManagedVersionsTest {
    static void pom(Path repo, String g, String a, String v, String body) throws Exception {
        Path dir = repo.resolve(g.replace('.', '/')).resolve(a).resolve(v);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(a + "-" + v + ".pom"), "<project><modelVersion>4.0.0</modelVersion>" + body + "</project>");
    }

    static String dep(String g, String a, String v) {
        return "<dependency><groupId>" + g + "</groupId><artifactId>" + a + "</artifactId><version>" + v + "</version></dependency>";
    }

    @Test void readsParentChainPropertiesAndManagedEntries() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        pom(repo, "org.demo", "bom", "1.0", "<groupId>org.demo</groupId><artifactId>bom</artifactId><version>1.0</version>"
                + "<properties><lib.version>2.5</lib.version></properties>"
                + "<dependencyManagement><dependencies>" + dep("org.lib", "lib", "${lib.version}") + dep("org.lib", "own", "${project.version}") + "</dependencies></dependencyManagement>");
        pom(repo, "org.demo", "starter-parent", "1.0", "<parent><groupId>org.demo</groupId><artifactId>bom</artifactId><version>1.0</version></parent><artifactId>starter-parent</artifactId>");
        ManagedVersions m = ManagedVersions.load(repo, "org.demo", "starter-parent", "1.0");
        assertTrue(m.available());
        assertEquals("2.5", m.versionOf("org.lib", "lib").orElse(null));
        assertEquals("1.0", m.versionOf("org.lib", "own").orElse(null));
        assertTrue(m.versionOf("org.lib", "other").isEmpty());
        assertTrue(m.notes().isEmpty());
    }

    @Test void followsImportedBomsAndOwnEntriesWinOverImports() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        pom(repo, "org.jackson", "jackson-bom", "2.17", "<dependencyManagement><dependencies>" + dep("org.jackson", "core", "2.17.2") + dep("org.jackson", "databind", "2.17.2") + "</dependencies></dependencyManagement>");
        pom(repo, "org.demo", "bom", "1.0", "<groupId>org.demo</groupId><artifactId>bom</artifactId><version>1.0</version><properties><j.version>2.17</j.version></properties>"
                + "<dependencyManagement><dependencies>"
                + "<dependency><groupId>org.jackson</groupId><artifactId>jackson-bom</artifactId><version>${j.version}</version><type>pom</type><scope>import</scope></dependency>"
                + dep("org.jackson", "databind", "2.18.0") + "</dependencies></dependencyManagement>");
        ManagedVersions m = ManagedVersions.load(repo, "org.demo", "bom", "1.0");
        assertEquals("2.17.2", m.versionOf("org.jackson", "core").orElse(null));
        assertEquals("2.18.0", m.versionOf("org.jackson", "databind").orElse(null));   // the pom's own entry wins over the import
    }

    @Test void parentEntriesWinOverImports() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        pom(repo, "org.imp", "imp-bom", "1", "<dependencyManagement><dependencies>" + dep("org.x", "x", "9") + "</dependencies></dependencyManagement>");
        pom(repo, "org.demo", "parent", "1", "<groupId>org.demo</groupId><artifactId>parent</artifactId><version>1</version><dependencyManagement><dependencies>" + dep("org.x", "x", "1") + "</dependencies></dependencyManagement>");
        pom(repo, "org.demo", "child", "1", "<parent><groupId>org.demo</groupId><artifactId>parent</artifactId><version>1</version></parent><artifactId>child</artifactId>"
                + "<dependencyManagement><dependencies><dependency><groupId>org.imp</groupId><artifactId>imp-bom</artifactId><version>1</version><type>pom</type><scope>import</scope></dependency></dependencies></dependencyManagement>");
        assertEquals("1", ManagedVersions.load(repo, "org.demo", "child", "1").versionOf("org.x", "x").orElse(null));
    }

    @Test void classifierAndNonJarEntriesAreIgnored() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        pom(repo, "org.demo", "bom", "1", "<groupId>org.demo</groupId><artifactId>bom</artifactId><version>1</version><dependencyManagement><dependencies>"
                + "<dependency><groupId>org.x</groupId><artifactId>tests</artifactId><version>1</version><classifier>tests</classifier></dependency>"
                + "<dependency><groupId>org.x</groupId><artifactId>doc</artifactId><version>1</version><type>zip</type></dependency>"
                + dep("org.x", "plain", "1") + "</dependencies></dependencyManagement>");
        ManagedVersions m = ManagedVersions.load(repo, "org.demo", "bom", "1");
        assertTrue(m.versionOf("org.x", "tests").isEmpty());
        assertTrue(m.versionOf("org.x", "doc").isEmpty());
        assertTrue(m.versionOf("org.x", "plain").isPresent());
    }

    @Test void unresolvedPropertiesAreSkippedNotGuessed() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        pom(repo, "org.demo", "bom", "1", "<groupId>org.demo</groupId><artifactId>bom</artifactId><version>1</version><dependencyManagement><dependencies>"
                + dep("org.x", "a", "${nowhere.version}") + dep("org.x", "b", "2") + "</dependencies></dependencyManagement>");
        ManagedVersions m = ManagedVersions.load(repo, "org.demo", "bom", "1");
        assertTrue(m.versionOf("org.x", "a").isEmpty());
        assertEquals("2", m.versionOf("org.x", "b").orElse(null));
    }

    @Test void missingPomIsReportedAndNothingIsAvailable() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        ManagedVersions m = ManagedVersions.load(repo, "org.demo", "absent", "1");
        assertFalse(m.available());
        assertTrue(m.notes().get(0).contains("org.demo:absent:1"));
        assertTrue(m.versionOf("a", "b").isEmpty());
    }

    @Test void missingImportIsReportedButTheRestIsStillRead() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        pom(repo, "org.demo", "bom", "1", "<groupId>org.demo</groupId><artifactId>bom</artifactId><version>1</version><dependencyManagement><dependencies>"
                + "<dependency><groupId>org.gone</groupId><artifactId>gone-bom</artifactId><version>1</version><type>pom</type><scope>import</scope></dependency>"
                + dep("org.x", "b", "2") + "</dependencies></dependencyManagement>");
        ManagedVersions m = ManagedVersions.load(repo, "org.demo", "bom", "1");
        assertTrue(m.available());
        assertEquals("2", m.versionOf("org.x", "b").orElse(null));
        assertTrue(m.notes().stream().anyMatch(n -> n.contains("org.gone:gone-bom:1")));
    }

    @Test void circularParentsStop() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        pom(repo, "org.demo", "a", "1", "<parent><groupId>org.demo</groupId><artifactId>b</artifactId><version>1</version></parent><artifactId>a</artifactId>");
        pom(repo, "org.demo", "b", "1", "<parent><groupId>org.demo</groupId><artifactId>a</artifactId><version>1</version></parent><artifactId>b</artifactId>");
        ManagedVersions m = ManagedVersions.load(repo, "org.demo", "a", "1");
        assertTrue(m.notes().stream().anyMatch(n -> n.contains("Circular")));
    }

    @Test void brokenXmlIsReportedNotThrown() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        Path dir = repo.resolve("org/demo/bad/1");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("bad-1.pom"), "<project><unclosed>");
        ManagedVersions m = ManagedVersions.load(repo, "org.demo", "bad", "1");
        assertFalse(m.available());
        assertFalse(m.notes().isEmpty());
    }

    @Test void entitiesAndDoctypesAreRefused() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        Path dir = repo.resolve("org/demo/evil/1");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("evil-1.pom"), "<?xml version=\"1.0\"?><!DOCTYPE project [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><project>&x;</project>");
        assertFalse(ManagedVersions.load(repo, "org.demo", "evil", "1").available());
    }

    @Test void noneAndNullRepositoryAreNotAvailable() {
        assertFalse(ManagedVersions.none("why").available());
        assertEquals("why", ManagedVersions.none("why").notes().get(0));
        assertFalse(ManagedVersions.load(null, "g", "a", "1").available());
    }

    @Test void suppliedPomsAreUsedWithoutAnyRepository() throws Exception {
        Path dir = Files.createTempDirectory("supplied");
        Path parent = dir.resolve("parent.xml");
        Files.writeString(parent, "<project><modelVersion>4.0.0</modelVersion><groupId>org.acme</groupId><artifactId>acme-parent</artifactId><version>7</version>"
                + "<properties><lib.version>3.1</lib.version></properties>"
                + "<dependencyManagement><dependencies>" + dep("org.lib", "lib", "${lib.version}") + "</dependencies></dependencyManagement></project>");
        Path unrelated = dir.resolve("broken.xml");
        Files.writeString(unrelated, "<not-a-pom/>");
        var index = ManagedVersions.index(java.util.List.of(parent, unrelated));
        assertEquals(java.util.Set.of("org.acme:acme-parent:7"), index.keySet());
        ManagedVersions m = ManagedVersions.load(null, index, "org.acme", "acme-parent", "7");
        assertTrue(m.available(), m.notes().toString());
        assertEquals("3.1", m.versionOf("org.lib", "lib").orElse(null));
        assertEquals("3.1", m.properties().get("lib.version"));
    }

    @Test void suppliedChildFindsItsParentInTheRepositoryAndTellsWhenItIsMissing() throws Exception {
        Path repo = Files.createTempDirectory("repo");
        pom(repo, "org.acme", "acme-parent", "7", "<groupId>org.acme</groupId><artifactId>acme-parent</artifactId><version>7</version>"
                + "<dependencyManagement><dependencies>" + dep("org.lib", "lib", "3.1") + "</dependencies></dependencyManagement>");
        Path dir = Files.createTempDirectory("supplied");
        Path child = dir.resolve("child.xml");
        Files.writeString(child, "<project><parent><groupId>org.acme</groupId><artifactId>acme-parent</artifactId><version>7</version></parent><artifactId>child</artifactId></project>");
        var index = ManagedVersions.index(java.util.List.of(child));
        assertTrue(index.containsKey("org.acme:child:7"));
        assertEquals("3.1", ManagedVersions.load(repo, index, "org.acme", "child", "7").versionOf("org.lib", "lib").orElse(null));
        ManagedVersions missing = ManagedVersions.load(repo, index, "org.acme", "nothing", "1");
        assertFalse(missing.available());
        assertTrue(missing.notes().get(0).contains("org.acme:nothing:1"));
    }

    @Test void coordinatesOfRejectsAnythingThatIsNotAUsablePom() {
        assertEquals("g:a:1", ManagedVersions.coordinatesOf("<project><groupId>g</groupId><artifactId>a</artifactId><version>1</version></project>".getBytes()));
        assertEquals("g:a:2", ManagedVersions.coordinatesOf("<project><parent><groupId>g</groupId><artifactId>p</artifactId><version>2</version></parent><artifactId>a</artifactId></project>".getBytes()));
        assertNull(ManagedVersions.coordinatesOf("<project><artifactId>a</artifactId></project>".getBytes()));
        assertNull(ManagedVersions.coordinatesOf("<project><groupId>g</groupId><artifactId>a</artifactId><version>${revision}</version></project>".getBytes()));
        assertNull(ManagedVersions.coordinatesOf("not xml".getBytes()));
        assertNull(ManagedVersions.coordinatesOf("<!DOCTYPE project [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><project/>".getBytes()));
    }
}
