package com.zolkric.jarreconstructor.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.springframework.stereotype.Service;

/** Reads one decompiled source file out of a job's result.zip. The path is looked up as an entry name, never as a file path. */
@Service
public class SourceReader {
    public static final long MAX_BYTES = 4L * 1024 * 1024;

    public static final class TooLarge extends RuntimeException {
        public TooLarge(String m) { super(m); }
    }

    /** True for a plain relative .java path such as com/acme/Foo.java. */
    public static boolean validPath(String p) {
        if (p == null || p.isEmpty() || p.length() > 512 || !p.endsWith(".java")) return false;
        if (p.startsWith("/") || p.contains("\\") || p.contains("\0") || p.contains(":")) return false;
        for (String seg : p.split("/", -1)) if (seg.isEmpty() || seg.equals(".") || seg.equals("..")) return false;
        return true;
    }

    public Optional<String> read(Path zip, String sourcePath) throws IOException {
        if (!validPath(sourcePath)) throw new IllegalArgumentException("Invalid source path");
        String want = "src/main/java/" + sourcePath;
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if (e.isDirectory() || !(n.equals(want) || n.endsWith("/" + want))) continue;
                try (InputStream in = zf.getInputStream(e)) {
                    byte[] data = in.readNBytes((int) MAX_BYTES + 1);
                    if (data.length > MAX_BYTES) throw new TooLarge("Source file is larger than " + MAX_BYTES / 1024 / 1024 + " MB");
                    return Optional.of(new String(data, StandardCharsets.UTF_8));
                }
            }
        }
        return Optional.empty();
    }
}
