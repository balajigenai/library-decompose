package com.zolkric.jarreconstructor.validation;

import static org.junit.jupiter.api.Assertions.*;

import com.zolkric.jarreconstructor.validation.diagnostics.SourceValidator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SourceValidatorTest {
    private final SourceValidator v = new SourceValidator();
    @TempDir Path dir;

    private Path write(String name, String text) throws Exception {
        Path f = dir.resolve(name);
        Files.writeString(f, text);
        return f;
    }

    @Test void validClassIsSuccess() throws Exception {
        assertEquals("SUCCESS", v.check(write("A.java", "package a.b;\npublic class A { }\n"), "a.b", "A").status());
    }

    @Test void missingFile() { assertEquals("MISSING", v.check(dir.resolve("none.java"), "a", "X").status()); }

    @Test void emptyFileFails() throws Exception { assertEquals("FAILED", v.check(write("E.java", ""), "a", "E").status()); }

    @Test void wrongPackageFails() throws Exception {
        assertEquals("FAILED", v.check(write("A.java", "package other;\npublic class A { }"), "a.b", "A").status());
    }

    @Test void missingDeclarationFails() throws Exception {
        assertEquals("FAILED", v.check(write("A.java", "package a;\n// nothing here\n"), "a", "A").status());
    }

    @Test void decompilerMarkerIsPartial() throws Exception {
        var c = v.check(write("A.java", "package a;\npublic class A { /* Couldn't be decompiled */ }"), "a", "A");
        assertEquals("PARTIAL", c.status());
        assertFalse(c.issues().isEmpty());
    }

    @Test void recordsAndInterfacesAreDeclarations() throws Exception {
        assertEquals("SUCCESS", v.check(write("R.java", "package a;\npublic record R(int x) { }"), "a", "R").status());
        assertEquals("SUCCESS", v.check(write("I.java", "package a;\npublic @interface I { }"), "a", "I").status());
    }

    @Test void caseInsensitiveDuplicates() {
        assertEquals(1, v.findDuplicates(List.of("a/Foo.java", "a/foo.java", "a/Bar.java")).size());
    }
}
