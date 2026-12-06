package com.zolkric.jarreconstructor.analysis.jar;

import com.zolkric.jarreconstructor.analysis.metadata.JarLayout;
import com.zolkric.jarreconstructor.analysis.metadata.NestedJar;
import com.zolkric.jarreconstructor.common.Fs;
import com.zolkric.jarreconstructor.common.JobExceptions;
import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.springframework.stereotype.Component;

/** Extracts application class files and nested JARs into the job workspace. Never loads or runs them. */
@Component
public class ClassExtractor {
    public record Extraction(int classCount, List<NestedJar> nestedJars, long bytesWritten) {}

    public Extraction extract(Path jar, JarLayout layout, boolean includeNested, Path classesDir, Path nestedDir,
                              JarReconProperties.Limits limits) throws IOException {
        Files.createDirectories(classesDir);
        long total = 0;
        int classes = 0;
        List<NestedJar> nested = new ArrayList<>();
        Set<String> usedNames = new HashSet<>();
        if (layout.nestedJarEntries().size() > limits.maxNestedJars() && includeNested) {
            throw new JobExceptions.InvalidArchive("Too many nested JARs (" + layout.nestedJarEntries().size()
                    + ", limit " + limits.maxNestedJars() + ")");
        }
        try (ZipFile zf = new ZipFile(jar.toFile())) {
            for (String entry : layout.classEntries()) {
                ZipEntry e = zf.getEntry(entry);
                if (e == null) continue;
                String rel = entry.substring(layout.classPrefix().length());
                Path out = Fs.safeResolve(classesDir, rel);
                try (InputStream in = zf.getInputStream(e)) {
                    total += Fs.copyBounded(in, out, Math.min(limits.maxEntryBytes(), limits.maxUncompressedBytes() - total));
                }
                classes++;
            }
            if (includeNested) {
                Files.createDirectories(nestedDir);
                int idx = 0;
                for (String entry : layout.nestedJarEntries()) {
                    ZipEntry e = zf.getEntry(entry);
                    if (e == null) continue;
                    String base = entry.substring(entry.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
                    if (!usedNames.add(base)) base = (++idx) + "-" + base;
                    Path out = Fs.safeResolve(nestedDir, base);
                    long size;
                    try (InputStream in = zf.getInputStream(e)) {
                        size = Fs.copyBounded(in, out, Math.min(limits.maxEntryBytes(), limits.maxUncompressedBytes() - total));
                    }
                    total += size;
                    nested.add(new NestedJar(entry, base, out, size));
                }
            }
        }
        return new Extraction(classes, nested, total);
    }
}
