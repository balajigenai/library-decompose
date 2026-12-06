package com.zolkric.jarreconstructor.analysis.jar;

import com.zolkric.jarreconstructor.analysis.metadata.JarLayout;
import com.zolkric.jarreconstructor.analysis.metadata.JarType;
import com.zolkric.jarreconstructor.common.Fs;
import com.zolkric.jarreconstructor.common.JobExceptions;
import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import org.springframework.stereotype.Component;

/** Reads the entry list and manifest. Detects standard / library / Spring Boot / multi-release layouts. */
@Component
public class JarInspector {
    private static final Pattern VERSIONED = Pattern.compile("^META-INF/versions/(\\d+)/.+");
    private static final String LOADER = "org/springframework/boot/loader/";
    private static final long MAX_MANIFEST = 1_048_576;

    public JarLayout inspect(Path jar, JarReconProperties.Limits limits) throws IOException {
        List<String> warnings = new ArrayList<>();
        List<String> names = new ArrayList<>();
        try (ZipFile zf = new ZipFile(jar.toFile())) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                if (names.size() >= limits.maxEntries()) throw new JobExceptions.InvalidArchive("Too many entries");
                Fs.checkEntryName(e.getName());
                if (!e.isDirectory()) names.add(e.getName());
            }
            Map<String, String> manifest = readManifest(zf);

            String mainClass = manifest.get("Main-Class");
            String startClass = manifest.get("Start-Class");
            String sbVersion = manifest.get("Spring-Boot-Version");
            boolean bootInf = names.stream().anyMatch(n -> n.startsWith("BOOT-INF/classes/") || n.startsWith("BOOT-INF/lib/"));
            boolean loaderMain = mainClass != null && mainClass.startsWith("org.springframework.boot.loader");
            boolean springBoot = bootInf || (loaderMain && manifest.containsKey("Spring-Boot-Version"));
            String prefix = springBoot ? "BOOT-INF/classes/" : "";

            List<String> classes = new ArrayList<>();
            List<String> nested = new ArrayList<>();
            List<String> pomProps = new ArrayList<>();
            List<String> pomXml = new ArrayList<>();
            Map<Integer, Integer> versioned = new TreeMap<>();
            int resources = 0;
            int loader = 0;
            boolean signed = false;
            boolean moduleInfo = false;

            for (String n : names) {
                if (n.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)")) signed = true;
                if (n.endsWith(".class")) {
                    Matcher vm = VERSIONED.matcher(n);
                    if (vm.matches()) {
                        versioned.merge(Integer.parseInt(vm.group(1)), 1, Integer::sum);
                    } else if (springBoot) {
                        if (n.startsWith(prefix)) classes.add(n);
                        else if (n.startsWith(LOADER)) loader++;
                    } else if (!n.startsWith("META-INF/")) {
                        if (n.equals("module-info.class")) moduleInfo = true;
                        classes.add(n);
                    }
                } else if (n.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                    nested.add(n);
                } else {
                    resources++;
                    if (n.startsWith("META-INF/maven/") && n.endsWith("/pom.properties")) pomProps.add(n);
                    if (n.startsWith("META-INF/maven/") && n.endsWith("/pom.xml")) pomXml.add(n);
                }
            }
            if (classes.isEmpty()) throw new JobExceptions.InvalidArchive("No application classes found in archive");

            boolean multiRelease = !versioned.isEmpty() || "true".equalsIgnoreCase(manifest.get("Multi-Release"));
            if (multiRelease && !versioned.isEmpty()) {
                warnings.add("Multi-release JAR: " + versioned + " versioned classes were detected. Only the base classes are "
                        + "reconstructed; versioned variants are reported but not decompiled.");
            }
            if (signed) warnings.add("JAR is signed. Signature files are not carried over and would be invalid after reconstruction.");
            if (moduleInfo) warnings.add("module-info.class detected; the module descriptor is not reconstructed.");
            if (springBoot && nested.isEmpty()) warnings.add("Spring Boot layout without BOOT-INF/lib entries.");

            JarType type = springBoot ? JarType.SPRING_BOOT : (mainClass != null ? JarType.STANDARD : JarType.LIBRARY);
            return new JarLayout(type, prefix, mainClass, startClass, sbVersion, multiRelease, signed, manifest, classes, nested,
                    versioned, pomProps, pomXml, names.size(), resources, loader, warnings);
        } catch (ZipException e) {
            throw new JobExceptions.InvalidArchive("Corrupt archive: " + e.getMessage());
        }
    }

    private Map<String, String> readManifest(ZipFile zf) throws IOException {
        ZipEntry e = zf.getEntry("META-INF/MANIFEST.MF");
        Map<String, String> out = new LinkedHashMap<>();
        if (e == null) return out;
        try (InputStream in = zf.getInputStream(e)) {
            byte[] bytes = in.readNBytes((int) MAX_MANIFEST + 1);
            if (bytes.length > MAX_MANIFEST) throw new JobExceptions.InvalidArchive("Manifest too large");
            Manifest mf = new Manifest(new java.io.ByteArrayInputStream(bytes));
            for (Map.Entry<Object, Object> a : mf.getMainAttributes().entrySet()) {
                out.put(((Attributes.Name) a.getKey()).toString(), String.valueOf(a.getValue()));
            }
        } catch (IOException ex) {
            throw new JobExceptions.InvalidArchive("Unreadable manifest: " + ex.getMessage());
        }
        return out;
    }
}
