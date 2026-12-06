package com.zolkric.jarreconstructor.resource.extractor;

import com.zolkric.jarreconstructor.analysis.metadata.JarLayout;
import com.zolkric.jarreconstructor.common.Fs;
import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import com.zolkric.jarreconstructor.resource.processor.ResourceProcessor;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.springframework.stereotype.Component;

/**
 * Copies non-class entries to src/main/resources, preserving paths. Spring Boot BOOT-INF/classes is flattened.
 * The manifest and embedded Maven metadata go to reports/original-meta (Maven regenerates the manifest).
 */
@Component
public class ResourceExtractor {
    private final ResourceProcessor processor;

    public ResourceExtractor(ResourceProcessor processor) { this.processor = processor; }

    public record Summary(int extracted, Map<String, Integer> byCategory, List<String> skipped, List<String> notes,
                          List<String> metadataFiles) {}

    public Summary extract(Path jar, JarLayout layout, Path resourcesDir, Path metaDir, JarReconProperties.Limits limits)
            throws IOException {
        Map<String, Integer> categories = new TreeMap<>();
        List<String> skipped = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        List<String> meta = new ArrayList<>();
        int extracted = 0;
        long total = 0;
        boolean sb = layout.springBoot();

        try (ZipFile zf = new ZipFile(jar.toFile())) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if (e.isDirectory() || n.endsWith(".class") || n.toLowerCase(Locale.ROOT).endsWith(".jar")) continue;

                Path target;
                if (n.equals("META-INF/MANIFEST.MF")) {
                    target = Fs.safeResolve(metaDir, "MANIFEST.MF");
                    meta.add(n);
                } else if (n.startsWith("META-INF/maven/")) {
                    target = Fs.safeResolve(metaDir, n.substring("META-INF/".length()));
                    meta.add(n);
                } else if (n.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)") || n.startsWith("META-INF/SIG-")) {
                    skipped.add(n + " (signature file)");
                    continue;
                } else if (n.startsWith("META-INF/versions/")) {
                    skipped.add(n + " (multi-release variant)");
                    continue;
                } else if (sb && n.startsWith("BOOT-INF/classes/")) {
                    target = Fs.safeResolve(resourcesDir, n.substring("BOOT-INF/classes/".length()));
                } else if (sb && (n.equals("BOOT-INF/classpath.idx") || n.equals("BOOT-INF/layers.idx"))) {
                    target = Fs.safeResolve(metaDir, n.substring("BOOT-INF/".length()));
                    meta.add(n);
                } else if (sb && (n.startsWith("BOOT-INF/") || n.startsWith("org/springframework/boot/loader/"))) {
                    skipped.add(n + " (Spring Boot packaging)");
                    continue;
                } else {
                    target = Fs.safeResolve(resourcesDir, n);
                }

                try (InputStream in = zf.getInputStream(e)) {
                    total += Fs.copyBounded(in, target, Math.min(limits.maxEntryBytes(), limits.maxUncompressedBytes() - total));
                }
                if (target.startsWith(resourcesDir.toAbsolutePath().normalize())) {
                    String rel = resourcesDir.toAbsolutePath().normalize().relativize(target).toString().replace('\\', '/');
                    categories.merge(processor.classify(rel), 1, Integer::sum);
                    extracted++;
                    if (rel.startsWith("META-INF/services/")) notes.add("ServiceLoader descriptor: " + rel);
                    if (rel.equals("META-INF/spring.factories") || rel.endsWith(".AutoConfiguration.imports"))
                        notes.add("Spring auto-configuration descriptor: " + rel);
                }
            }
        }
        if (skipped.size() > 200) {
            int n = skipped.size();
            skipped = new ArrayList<>(skipped.subList(0, 200));
            skipped.add("... " + (n - 200) + " more");
        }
        return new Summary(extracted, categories, skipped, notes, meta);
    }
}
