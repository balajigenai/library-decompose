package com.zolkric.jarreconstructor.dependency;

import static org.junit.jupiter.api.Assertions.*;

import com.zolkric.jarreconstructor.dependency.analyzer.JdkPackages;
import com.zolkric.jarreconstructor.dependency.analyzer.KnownLibraries;
import com.zolkric.jarreconstructor.dependency.model.DependencyRecord;
import com.zolkric.jarreconstructor.dependency.resolver.DependencyResolver;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DependencyTest {
    @TempDir Path repo;

    @Test void jdkClassesAreRecognised() {
        assertEquals("java.base", JdkPackages.moduleOf("java/util/List"));
        assertNull(JdkPackages.moduleOf("org/slf4j/Logger"));
    }

    @Test void longestPrefixWins() {
        var k = new KnownLibraries();
        assertEquals("jackson-databind", k.match("com/fasterxml/jackson/databind/ObjectMapper").orElseThrow().artifactId());
        assertEquals("logback-classic", k.match("ch/qos/logback/classic/Logger").orElseThrow().artifactId());
        assertTrue(k.match("com/unknown/vendor/Thing").isEmpty());
    }

    @Test void resolverStatuses() throws Exception {
        Path dir = repo.resolve("org/slf4j/slf4j-api/2.0.9");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("slf4j-api-2.0.9.jar"), "x");
        var inRepo = new DependencyRecord("org.slf4j", "slf4j-api", "2.0.9", "EXTERNAL", "m", "CONFIRMED", "", "", "compile");
        var missing = new DependencyRecord("a", "b", "1", "EXTERNAL", "m", "HIGH", "", "", "compile");
        var bundled = new DependencyRecord("a", "c", "1", "NESTED", "m", "CONFIRMED", "", "", "compile");
        var noVersion = new DependencyRecord("a", "d", null, "EXTERNAL", "m", "HIGH", "", "", "compile");
        var noCoords = new DependencyRecord(null, null, null, "EXTERNAL", "m", "UNRESOLVED", "", "", "compile");
        var jdk = new DependencyRecord("jdk", "java.base", null, "JDK", "m", "CONFIRMED", "", "", "compile");
        var out = DependencyResolver.resolve(List.of(inRepo, missing, bundled, noVersion, noCoords, jdk), repo);
        assertEquals(List.of("RESOLVED", "NOT_IN_REPOSITORY", "BUNDLED", "UNRESOLVED_VERSION", "UNRESOLVED_COORDINATES", "NOT_APPLICABLE"),
                out.stream().map(DependencyRecord::resolution).toList());
    }

    @Test void groupIsInferredFromFileNamePatternsLongestFirst() {
        var k = new KnownLibraries();
        assertEquals("org.springframework.security", k.groupByArtifactPattern("spring-security-core").orElseThrow());
        assertEquals("org.springframework", k.groupByArtifactPattern("spring-aspects").orElseThrow());
        assertEquals("org.hibernate.orm", k.groupByArtifactPattern("hibernate-core").orElseThrow());
        assertEquals("org.hibernate.common", k.groupByArtifactPattern("hibernate-commons-annotations").orElseThrow());
        assertEquals("org.apache.tomcat.embed", k.groupByArtifactPattern("tomcat-embed-core").orElseThrow());
        assertEquals("io.opentelemetry", k.groupByArtifactPattern("opentelemetry-api").orElseThrow());
        assertTrue(k.groupByArtifactPattern("some-vendor-lib").isEmpty());
    }
}
