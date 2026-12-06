package com.zolkric.jarreconstructor.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SourceReaderTest {
    @TempDir Path tmp;

    private Path zip(String prefix, byte[] big) throws IOException {
        Path z = tmp.resolve("r.zip");
        try (OutputStream o = Files.newOutputStream(z); ZipOutputStream out = new ZipOutputStream(o)) {
            out.putNextEntry(new ZipEntry(prefix + "src/main/java/com/acme/Foo.java"));
            out.write("package com.acme; class Foo {}".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            out.putNextEntry(new ZipEntry(prefix + "src/main/java/com/acme/Big.java"));
            out.write(big);
            out.closeEntry();
            out.putNextEntry(new ZipEntry(prefix + "pom.xml"));
            out.write("<project/>".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        return z;
    }

    @Test
    void readsEntryWithAndWithoutTopLevelFolder() throws IOException {
        SourceReader r = new SourceReader();
        assertEquals("package com.acme; class Foo {}", r.read(zip("", new byte[1]), "com/acme/Foo.java").orElseThrow());
        assertEquals("package com.acme; class Foo {}", r.read(zip("proj/", new byte[1]), "com/acme/Foo.java").orElseThrow());
    }

    @Test
    void missingEntryIsEmptyAndOnlyJavaSourcesAreReachable() throws IOException {
        SourceReader r = new SourceReader();
        Path z = zip("", new byte[1]);
        assertTrue(r.read(z, "com/acme/Nope.java").isEmpty());
        assertFalse(SourceReader.validPath("pom.xml"));
    }

    @Test
    void rejectsTraversalAndOddPaths() {
        for (String bad : new String[] {null, "", "../x/Foo.java", "com/../Foo.java", "/etc/Foo.java", "com\\acme\\Foo.java",
                "com//Foo.java", "C:/Foo.java", "com/acme/Foo.class", "./Foo.java", "a\0b.java"})
            assertFalse(SourceReader.validPath(bad));
        assertTrue(SourceReader.validPath("com/acme/Foo.java"));
    }

    @Test
    void refusesOversizedSource() throws IOException {
        Path z = zip("", new byte[(int) SourceReader.MAX_BYTES + 10]);
        try { new SourceReader().read(z, "com/acme/Big.java"); throw new AssertionError("expected TooLarge"); }
        catch (SourceReader.TooLarge e) { assertTrue(e.getMessage().contains("MB")); }
    }
}
