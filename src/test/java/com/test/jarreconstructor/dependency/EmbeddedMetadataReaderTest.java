package com.test.jarreconstructor.dependency;

import static org.junit.jupiter.api.Assertions.*;

import com.test.jarreconstructor.dependency.analyzer.EmbeddedMetadataReader;
import com.test.jarreconstructor.dependency.analyzer.EmbeddedMetadataReader.PomDependency;
import com.test.jarreconstructor.reconstruction.pom.ManagedVersions;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class EmbeddedMetadataReaderTest {
    private static final String ENTRY = "META-INF/maven/org.acme/lib-rest/pom.xml";

    private static ZipFile jarWithPom(String pom) throws Exception {
        Path f = Files.createTempFile("embedded", ".jar");
        try (OutputStream os = Files.newOutputStream(f); ZipOutputStream z = new ZipOutputStream(os)) {
            z.putNextEntry(new ZipEntry(ENTRY));
            z.write(pom.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        return new ZipFile(f.toFile());
    }

    private static final String POM = "<project><parent><groupId>org.acme</groupId><artifactId>acme-parent</artifactId><version>7</version></parent>"
            + "<artifactId>lib-rest</artifactId>"
            + "<dependencies>"
            + "<dependency><groupId>org.lib</groupId><artifactId>managed</artifactId></dependency>"
            + "<dependency><groupId>org.lib</groupId><artifactId>viaprop</artifactId><version>${viaprop.version}</version></dependency>"
            + "<dependency><groupId>org.lib</groupId><artifactId>unknown</artifactId></dependency>"
            + "<dependency><groupId>org.lib</groupId><artifactId>local</artifactId></dependency>"
            + "<dependency><groupId>org.lib</groupId><artifactId>fixed</artifactId><version>1.0</version><scope>provided</scope></dependency>"
            + "</dependencies>"
            + "<dependencyManagement><dependencies><dependency><groupId>org.lib</groupId><artifactId>local</artifactId><version>9.9</version></dependency></dependencies></dependencyManagement></project>";

    private static ManagedVersions parent() throws Exception {
        Path dir = Files.createTempDirectory("supplied");
        Path p = dir.resolve("parent.xml");
        Files.writeString(p, "<project><groupId>org.acme</groupId><artifactId>acme-parent</artifactId><version>7</version>"
                + "<properties><viaprop.version>4.2</viaprop.version></properties>"
                + "<dependencyManagement><dependencies><dependency><groupId>org.lib</groupId><artifactId>managed</artifactId><version>2.0</version></dependency></dependencies></dependencyManagement></project>");
        Map<String, Path> idx = ManagedVersions.index(List.of(p));
        return ManagedVersions.load(null, idx, "org.acme", "acme-parent", "7");
    }

    private static PomDependency find(List<PomDependency> l, String a) {
        return l.stream().filter(d -> a.equals(d.artifactId())).findFirst().orElseThrow();
    }

    @Test void withoutAParentVersionsStayUnknown() throws Exception {
        try (ZipFile z = jarWithPom(POM)) {
            List<PomDependency> deps = EmbeddedMetadataReader.readDependencies(z, ENTRY);
            assertNull(find(deps, "managed").version());
            assertNull(find(deps, "viaprop").version());
            assertEquals("9.9", find(deps, "local").version());
            assertEquals("1.0", find(deps, "fixed").version());
            assertEquals("provided", find(deps, "fixed").scope());
        }
    }

    @Test void parentFillsManagedVersionsAndProperties() throws Exception {
        try (ZipFile z = jarWithPom(POM)) {
            List<PomDependency> deps = EmbeddedMetadataReader.readDependencies(z, ENTRY, parent());
            assertEquals("2.0", find(deps, "managed").version());
            assertEquals("the parent pom", find(deps, "managed").versionFrom());
            assertEquals("4.2", find(deps, "viaprop").version());
            assertNull(find(deps, "unknown").version());           // nothing is guessed
            assertEquals("9.9", find(deps, "local").version());
            assertEquals("this pom's dependencyManagement", find(deps, "local").versionFrom());
            assertNull(find(deps, "fixed").versionFrom());
        }
    }

    @Test void readsTheParentReference() throws Exception {
        try (ZipFile z = jarWithPom(POM)) {
            var p = EmbeddedMetadataReader.readParent(z, ENTRY);
            assertEquals("org.acme:acme-parent:7", p.groupId() + ":" + p.artifactId() + ":" + p.version());
        }
        try (ZipFile z = jarWithPom("<project><groupId>g</groupId><artifactId>lib-rest</artifactId></project>")) {
            assertNull(EmbeddedMetadataReader.readParent(z, ENTRY));
        }
    }
}
