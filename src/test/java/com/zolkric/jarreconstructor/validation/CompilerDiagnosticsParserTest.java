package com.zolkric.jarreconstructor.validation;

import static org.junit.jupiter.api.Assertions.*;

import com.zolkric.jarreconstructor.validation.diagnostics.CompilerDiagnosticsParser;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompilerDiagnosticsParserTest {
    @Test void parsesJavacErrorsAndSymbols() {
        var r = CompilerDiagnosticsParser.parse(List.of(
                "[INFO] Compiling 2 source files",
                "[ERROR] /work/build/src/main/java/com/acme/Foo.java:[10,8] package org.slf4j does not exist",
                "[ERROR] /work/build/src/main/java/com/acme/Foo.java:[12,5] cannot find symbol",
                "[ERROR]   symbol:   class Logger",
                "[ERROR]   location: class com.acme.Foo"));
        assertEquals(2, r.errors().size());
        assertEquals("com/acme/Foo.java", r.errors().get(0).file());
        assertEquals(10, r.errors().get(0).line());
        assertTrue(r.missingPackages().contains("org.slf4j"));
        assertTrue(r.unresolvedSymbols().contains("class Logger"));
        assertTrue(r.failedFiles().contains("com/acme/Foo.java"));
        assertTrue(r.hasCompilerErrors());
    }

    @Test void recognisesDependencyResolutionFailure() {
        var r = CompilerDiagnosticsParser.parse(List.of(
                "[ERROR] Failed to execute goal on project x: Could not resolve dependencies for project a:b:jar:1: Cannot access central in offline mode"));
        assertFalse(r.hasCompilerErrors());
        assertEquals(1, r.resolutionErrors().size());
    }

    @Test void cleanBuildHasNoDiagnostics() {
        var r = CompilerDiagnosticsParser.parse(List.of("[INFO] BUILD SUCCESS"));
        assertTrue(r.errors().isEmpty());
        assertTrue(r.resolutionErrors().isEmpty());
    }

    @Test void repeatedErrorsFromTheMavenSummaryAreCountedOnce() {
        String e = "[ERROR] /w/src/main/java/com/acme/Foo.java:[111,74] incompatible types: java.lang.Object cannot be converted to com.acme.Foo.Filter";
        var r = CompilerDiagnosticsParser.parse(List.of(e, "[ERROR] Failed to execute goal", e));
        assertEquals(1, r.errors().size());
    }
}
