package com.zolkric.jarreconstructor.security;

import com.zolkric.jarreconstructor.common.Fs;
import com.zolkric.jarreconstructor.common.JobExceptions;
import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import org.springframework.stereotype.Component;

/** Validates an untrusted upload before it is queued. Nothing in the archive is ever executed. */
@Component
public class ArchiveGuard {
    private final JarReconProperties.Limits limits;

    public ArchiveGuard(JarReconProperties props) { this.limits = props.limits(); }

    public void validate(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] magic = in.readNBytes(4);
            if (magic.length < 4 || magic[0] != 'P' || magic[1] != 'K') throw new JobExceptions.InvalidArchive("Not a ZIP/JAR file");
        }
        long total = 0;
        int entries = 0;
        int classes = 0;
        try (ZipFile zf = new ZipFile(file.toFile())) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                if (++entries > limits.maxEntries()) throw new JobExceptions.InvalidArchive("Too many entries (limit " + limits.maxEntries() + ")");
                Fs.checkEntryName(e.getName());
                long size = e.getSize();
                long compressed = e.getCompressedSize();
                if (size > limits.maxEntryBytes()) throw new JobExceptions.InvalidArchive("Entry too large: " + e.getName());
                if (compressed > 0 && size > 1_048_576 && size / compressed > limits.maxRatio())
                    throw new JobExceptions.InvalidArchive("Suspicious compression ratio: " + e.getName());
                total += Math.max(size, 0);
                if (total > limits.maxUncompressedBytes()) throw new JobExceptions.InvalidArchive("Total uncompressed size exceeds limit");
                if (!e.isDirectory() && e.getName().endsWith(".class")) classes++;
            }
        } catch (ZipException e) {
            throw new JobExceptions.InvalidArchive("Corrupt archive: " + e.getMessage());
        }
        if (classes == 0) throw new JobExceptions.InvalidArchive("Archive contains no .class files");
    }
}
