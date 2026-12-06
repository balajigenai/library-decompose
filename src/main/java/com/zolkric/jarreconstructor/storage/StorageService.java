package com.zolkric.jarreconstructor.storage;

import com.zolkric.jarreconstructor.common.Fs;
import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** Local filesystem storage. Layout: base/jobs/JOB-n/{input,work,project/reports,result.zip}. */
@Service
public class StorageService {
    private static final Pattern JOB_ID = Pattern.compile("^JOB-\\d+$");
    private final Path base;

    public record Stored(Path path, String sha256, long size) {}

    public StorageService(JarReconProperties props) {
        this.base = Path.of(props.storage().baseDir()).toAbsolutePath().normalize().resolve("jobs");
    }

    public Path jobDir(String jobId) {
        if (!JOB_ID.matcher(jobId).matches()) throw new IllegalArgumentException("Invalid job id");
        return base.resolve(jobId);
    }
    public Path inputJar(String jobId) { return jobDir(jobId).resolve("input").resolve("original.jar"); }
    public Path workDir(String jobId) { return jobDir(jobId).resolve("work"); }
    public Path projectDir(String jobId) { return jobDir(jobId).resolve("project"); }
    public Path reportsDir(String jobId) { return projectDir(jobId).resolve("reports"); }
    public Path resultZip(String jobId) { return jobDir(jobId).resolve("result.zip"); }

    public Stored storeInput(String jobId, InputStream in) throws IOException {
        Path target = inputJar(jobId);
        Files.createDirectories(target.getParent());
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream dis = new DigestInputStream(in, md)) {
                Files.copy(dis, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return new Stored(target, HexFormat.of().formatHex(md.digest()), Files.size(target));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public void deleteJob(String jobId) throws IOException { Fs.deleteRecursively(jobDir(jobId)); }
}
