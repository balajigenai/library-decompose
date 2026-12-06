package com.zolkric.jarreconstructor.common;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.stream.Stream;

public final class Fs {
    private Fs() {}

    public static void deleteRecursively(Path p) throws IOException {
        if (!Files.exists(p)) return;
        try (Stream<Path> s = Files.walk(p)) {
            for (Path x : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) Files.delete(x);
        }
    }

    public static String sha256(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            for (int r; (r = in.read(buf)) > 0; ) md.update(buf, 0, r);
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** ZIP Slip / path traversal defence for archive entry names. */
    public static void checkEntryName(String name) {
        if (name == null || name.isEmpty() || name.indexOf('\0') >= 0 || name.indexOf('\\') >= 0
                || name.startsWith("/") || (name.length() > 1 && name.charAt(1) == ':')) {
            throw new JobExceptions.InvalidArchive("Unsafe entry name: " + name);
        }
        for (String seg : name.split("/")) {
            if (seg.equals("..")) throw new JobExceptions.InvalidArchive("Path traversal entry: " + name);
        }
    }

    public static Path safeResolve(Path root, String entryName) {
        checkEntryName(entryName);
        Path base = root.toAbsolutePath().normalize();
        Path out = base.resolve(entryName).normalize();
        if (!out.startsWith(base)) throw new JobExceptions.InvalidArchive("Entry escapes target directory: " + entryName);
        return out;
    }

    /** Declared ZIP sizes can lie, so the real byte count is enforced while copying. */
    public static long copyBounded(InputStream in, Path out, long max) throws IOException {
        Files.createDirectories(out.getParent());
        long total = 0;
        try (OutputStream os = Files.newOutputStream(out)) {
            byte[] buf = new byte[16384];
            for (int r; (r = in.read(buf)) > 0; ) {
                total += r;
                if (total > max) throw new JobExceptions.InvalidArchive("Entry exceeds size limit: " + out.getFileName());
                os.write(buf, 0, r);
            }
        } catch (JobExceptions.InvalidArchive e) {
            Files.deleteIfExists(out);
            throw e;
        }
        return total;
    }
}
