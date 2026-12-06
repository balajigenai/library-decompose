package com.test.jarreconstructor.validation.repair;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import com.test.jarreconstructor.validation.diagnostics.CompilerDiagnosticsParser;
import com.test.jarreconstructor.validation.diagnostics.DiagnosticHints;
import com.test.jarreconstructor.validation.diagnostics.CompilerDiagnosticsParser.Diagnostic;
import com.test.jarreconstructor.validation.repair.RepairRules;

class RepairRulesTest {

    @Test
    void acceptsFileWithFewerErrors() {
        Set<String> ok = RepairRules.accepted(Set.of("a/A.java"), Map.of("a/A.java", 2, "b/B.java", 1), Map.of("b/B.java", 1));
        assertEquals(Set.of("a/A.java"), ok);
    }

    @Test
    void rejectsFileThatIsNotBetter() {
        assertTrue(RepairRules.accepted(Set.of("a/A.java"), Map.of("a/A.java", 1), Map.of("a/A.java", 1)).isEmpty());
        assertTrue(RepairRules.accepted(Set.of("a/A.java"), Map.of("a/A.java", 1), Map.of("a/A.java", 3)).isEmpty());
    }

    @Test
    void rejectsEverythingWhenAnotherFileRegressed() {
        Set<String> ok = RepairRules.accepted(Set.of("a/A.java"), Map.of("a/A.java", 2, "b/B.java", 1),
                Map.of("b/B.java", 2));
        assertTrue(ok.isEmpty());
    }

    @Test
    void acceptsEachCandidateIndependently() {
        Set<String> ok = RepairRules.accepted(Set.of("a/A.java", "c/C.java"), Map.of("a/A.java", 1, "c/C.java", 1),
                Map.of("c/C.java", 2));
        assertEquals(Set.of("a/A.java"), ok);
    }

    @Test
    void classifiesCodeErrorFilesAndExcludesDependencyErrors() {
        var r = new CompilerDiagnosticsParser.Result(List.of(
                new Diagnostic("a/A.java", 1, 1, "incompatible types: java.lang.Object cannot be converted to Foo"),
                new Diagnostic("b/B.java", 1, 1, "package org.x does not exist"),
                new Diagnostic("b/B.java", 2, 1, "incompatible types: String cannot be converted to int"),
                new Diagnostic("c/C.java", 1, 1, "cannot find symbol")),
                Set.of(), Set.of(), List.of(), Set.of());
        assertEquals(Set.of("a/A.java", "c/C.java"), CompilerDiagnosticsParser.codeErrorFiles(r));
    }

    @Test
    void hintForLostGenericArgument() {
        var h = DiagnosticHints.hint("incompatible types: java.lang.Object cannot be converted to com.x.Filter");
        assertTrue(h.isPresent());
        assertTrue(h.get().contains("List.<Foo>of()"));
    }

    @Test
    void noHintForUnknownMessage() {
        assertFalse(DiagnosticHints.hint("something unrelated").isPresent());
        assertFalse(DiagnosticHints.hint(null).isPresent());
    }
}
