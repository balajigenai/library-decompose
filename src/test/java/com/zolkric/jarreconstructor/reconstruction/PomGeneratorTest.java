package com.zolkric.jarreconstructor.reconstruction;

import static org.junit.jupiter.api.Assertions.*;

import com.zolkric.jarreconstructor.reconstruction.pom.PomGenerator;
import java.util.List;
import org.junit.jupiter.api.Test;

class PomGeneratorTest {
    private final PomGenerator.Coordinates c = new PomGenerator.Coordinates("com.acme", "app", "1.0.0");

    @Test void plainLibraryHasNoBootParent() {
        String pom = PomGenerator.shipped(c, 17, "3.13.0", List.of(), "n");
        assertFalse(pom.contains("spring-boot"));
        assertTrue(pom.contains("<maven.compiler.release>17<"));
    }

    @Test void bootApplicationGetsParentPluginAndMainClass() {
        String pom = PomGenerator.shipped(c, 17, "3.13.0", List.of(), "n", new PomGenerator.Boot("3.3.5", "com.acme.App"));
        assertTrue(pom.contains("<artifactId>spring-boot-starter-parent</artifactId>"));
        assertTrue(pom.contains("<version>3.3.5</version>"));
        assertTrue(pom.contains("<mainClass>com.acme.App</mainClass>"));
        assertTrue(pom.contains("<goal>repackage</goal>"));
    }

    @Test void bootWithoutVersionGetsNoParent() {
        String pom = PomGenerator.shipped(c, 17, "3.13.0", List.of(), "n", new PomGenerator.Boot(null, "com.acme.App"));
        assertFalse(pom.contains("spring-boot-starter-parent"));
    }

    @Test void validationPomNeverHasParent() {
        String pom = PomGenerator.validation(c, 17, "3.13.0", List.of(), java.util.Map.of());
        assertFalse(pom.contains("<parent>"));
    }

    @Test void xmlSpecialCharactersAreEscaped() {
        var d = new com.zolkric.jarreconstructor.dependency.model.DependencyRecord("a", "b<c", "1", "EXTERNAL", "m", "HIGH", "RESOLVED", "e", "compile");
        assertTrue(PomGenerator.shipped(c, 17, "3.13.0", List.of(d), "n").contains("b&lt;c"));
    }

    @Test void validationPomIncludesBundledJarsEvenWithoutCoordinates() {
        var noGroup = new com.zolkric.jarreconstructor.dependency.model.DependencyRecord(null, "spring-security-core", "6.3.3", "NESTED", "FILENAME_ONLY", "PROBABLE", "UNRESOLVED_COORDINATES", "e", "compile");
        var noVersion = new com.zolkric.jarreconstructor.dependency.model.DependencyRecord(null, "legacy", null, "NESTED", "FILENAME_ONLY", "PROBABLE", "UNRESOLVED_COORDINATES", "e", "compile");
        var files = java.util.Map.of("spring-security-core-6.3.3.jar", java.nio.file.Path.of("/w/nested/spring-security-core-6.3.3.jar"),
                "legacy.jar", java.nio.file.Path.of("/w/nested/legacy.jar"));
        String pom = PomGenerator.validation(c, 17, "3.13.0", List.of(noGroup, noVersion), files);
        assertTrue(pom.contains("<artifactId>spring-security-core</artifactId>"));
        assertTrue(pom.contains("<groupId>bundled</groupId>"));
        assertTrue(pom.contains("spring-security-core-6.3.3.jar</systemPath>"));
        assertTrue(pom.contains("<artifactId>legacy</artifactId>"));
        assertTrue(pom.contains("<version>0</version>"));
    }

    @Test void shippedPomStillListsUnknownCoordinatesAsTodo() {
        var noGroup = new com.zolkric.jarreconstructor.dependency.model.DependencyRecord(null, "legacy", "1", "NESTED", "FILENAME_ONLY", "PROBABLE", "UNRESOLVED_COORDINATES", "e", "compile");
        String pom = PomGenerator.shipped(c, 17, "3.13.0", List.of(noGroup), "n");
        assertTrue(pom.contains("TODO unresolved"));
        assertFalse(pom.contains("<groupId>bundled</groupId>"));
    }
}
