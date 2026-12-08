package com.test.jarreconstructor.reconstruction;

import static org.junit.jupiter.api.Assertions.*;

import com.test.jarreconstructor.reconstruction.project.ZipFilter;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class ZipFilterTest {
    private static Path zip(String... names) throws Exception {
        Path f = Files.createTempFile("in", ".zip");
        try (OutputStream os = Files.newOutputStream(f); ZipOutputStream z = new ZipOutputStream(os)) {
            for (String n : names) {
                z.putNextEntry(new ZipEntry(n));
                if (!n.endsWith("/")) z.write(("content of " + n).getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return f;
    }

    private static Set<String> names(Path f) throws Exception {
        Set<String> s = new TreeSet<>();
        try (ZipFile z = new ZipFile(f.toFile())) { z.stream().forEach(e -> s.add(e.getName())); }
        return s;
    }

    @Test void dropsOnlyTheTopLevelFolderAndKeepsContentOfTheRest() throws Exception {
        Path in = zip("pom.xml", "README.md", "reports/", "reports/summary.json", "reports/original-metadata/MANIFEST.MF",
                "src/main/java/A.java", "src/main/resources/reports/template.txt", "reports-old.txt");
        Path out = Files.createTempFile("out", ".zip");
        int skipped = ZipFilter.withoutTopLevelFolder(in, out, "reports");
        assertEquals(3, skipped);
        assertEquals(Set.of("README.md", "pom.xml", "reports-old.txt", "src/main/java/A.java", "src/main/resources/reports/template.txt"), names(out));
        try (ZipFile z = new ZipFile(out.toFile())) {
            assertEquals("content of pom.xml", new String(z.getInputStream(z.getEntry("pom.xml")).readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test void zipWithoutThatFolderIsCopiedUnchanged() throws Exception {
        Path in = zip("pom.xml", "src/A.java");
        Path out = Files.createTempFile("out", ".zip");
        assertEquals(0, ZipFilter.withoutTopLevelFolder(in, out, "reports"));
        assertEquals(Set.of("pom.xml", "src/A.java"), names(out));
    }
}
