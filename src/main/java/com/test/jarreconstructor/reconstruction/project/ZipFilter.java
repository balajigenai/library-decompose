package com.test.jarreconstructor.reconstruction.project;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Copies a zip without one top-level folder. Plain code, no Spring. */
public final class ZipFilter {
    private ZipFilter() {}

    /**
     * Writes {@code target} with every entry of {@code source} except those inside the top-level folder {@code folder}
     * (for example "reports"). Only that exact folder at the root is dropped: {@code src/main/resources/reports/} and
     * {@code reports-old.txt} stay. Returns the number of entries left out.
     */
    public static int withoutTopLevelFolder(Path source, Path target, String folder) throws IOException {
        String prefix = folder.endsWith("/") ? folder : folder + "/";
        int skipped = 0;
        try (ZipFile zf = new ZipFile(source.toFile());
             ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(target))) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                if (name.startsWith(prefix) || name.equals(folder)) { skipped++; continue; }
                out.putNextEntry(new ZipEntry(name));
                if (!e.isDirectory()) try (InputStream in = zf.getInputStream(e)) { in.transferTo(out); }
                out.closeEntry();
            }
        }
        return skipped;
    }
}
