package com.test.jarreconstructor.validation.repair;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import org.junit.jupiter.api.Test;

import com.test.jarreconstructor.validation.diagnostics.CompilerDiagnosticsParser.Diagnostic;
import com.test.jarreconstructor.validation.repair.SourceFixers;

class SourceFixersTest {
    private static Diagnostic err(int line, int col, String msg) { return new Diagnostic("a/B.java", line, col, msg); }

    @Test void typedEmptyListInForEach() {
        String src = "class B {\n    void f(boolean c, java.util.List<Foo> a) {\n        for (Foo x : c ? a : List.of()) { use(x); }\n    }\n}";
        var r = SourceFixers.apply(src, List.of(err(3, 30, "incompatible types: Object cannot be converted to Foo")));
        assertTrue(r.changed());
        assertTrue(r.source().contains("c ? a : List.<Foo>of()"));
        assertEquals("typed-empty-collection", r.fixes().get(0).rule());
    }

    @Test void collectionsEmptySetAndQualifiedType() {
        String src = "for (final Foo x : Collections.emptySet()) {}";
        var r = SourceFixers.apply(src, List.of(err(1, 20, "incompatible types: java.lang.Object cannot be converted to com.acme.Foo")));
        assertEquals("for (final Foo x : Collections.<Foo>emptySet()) {}", r.source());
    }

    @Test void castDeclaration() {
        String src = "        Foo x = map.get(key);";
        var r = SourceFixers.apply(src, List.of(err(1, 17, "incompatible types: Object cannot be converted to Foo")));
        assertEquals("        Foo x = (Foo) (map.get(key));", r.source());
    }

    @Test void castReturn() {
        String src = "        return cache.get(k);";
        var r = SourceFixers.apply(src, List.of(err(1, 16, "incompatible types: Object cannot be converted to com.acme.Foo")));
        assertEquals("        return (com.acme.Foo) (cache.get(k));", r.source());
    }

    @Test void leavesOtherErrorsAndPrimitivesAlone() {
        String src = "        int x = map.get(key);\n        foo.bar();";
        var r = SourceFixers.apply(src, List.of(
                err(1, 17, "incompatible types: Object cannot be converted to int"),
                err(2, 9, "cannot find symbol")));
        assertFalse(r.changed());
        assertEquals(src, r.source());
    }

    @Test void doesNotCastTwiceOrNewExpressions() {
        String src = "        Foo x = (Foo) y;\n        Foo z = new Foo();";
        var r = SourceFixers.apply(src, List.of(
                err(1, 17, "incompatible types: Object cannot be converted to Foo"),
                err(2, 17, "incompatible types: Object cannot be converted to Foo")));
        assertFalse(r.changed());
    }

    @Test void ignoresOutOfRangeLines() {
        var r = SourceFixers.apply("x", List.of(err(9, 1, "incompatible types: Object cannot be converted to Foo")));
        assertFalse(r.changed());
    }
}
