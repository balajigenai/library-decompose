package com.zolkric.jarreconstructor.reconstruction.project;

import java.io.IOException;
import java.nio.file.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Component;

@Component
public class ProjectPackager {
    /** Zips the project directory (without build output) into result.zip. */
    public void zip(Path projectDir, Path zipFile) throws IOException {
        Files.createDirectories(zipFile.getParent());
        Files.deleteIfExists(zipFile);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zipFile));
             Stream<Path> s = Files.walk(projectDir)) {
            for (Path p : (Iterable<Path>) s.sorted()::iterator) {
                Path rel = projectDir.relativize(p);
                String name = rel.toString().replace('\\', '/');
                if (name.isEmpty() || name.equals("target") || name.startsWith("target/")) continue;
                if (Files.isDirectory(p)) continue;
                out.putNextEntry(new ZipEntry(name));
                Files.copy(p, out);
                out.closeEntry();
            }
        }
    }

    /** Copies a project tree, skipping the reports and build output. */
    public void copyForBuild(Path from, Path to) throws IOException {
        if (Files.exists(to)) com.zolkric.jarreconstructor.common.Fs.deleteRecursively(to);
        try (Stream<Path> s = Files.walk(from)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String rel = from.relativize(p).toString().replace('\\', '/');
                if (rel.startsWith("target") || rel.startsWith("reports")) continue;
                Path t = to.resolve(rel);
                if (Files.isDirectory(p)) Files.createDirectories(t);
                else { Files.createDirectories(t.getParent()); Files.copy(p, t, StandardCopyOption.REPLACE_EXISTING); }
            }
        }
        Files.createDirectories(to);
    }
}
