package com.zolkric.jarreconstructor.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Per-job structured log (JSON lines), shipped inside the project ZIP, plus the normal application log. */
public final class JobLog {
    private static final Logger LOG = LoggerFactory.getLogger(JobLog.class);
    private final Path file;
    private final String jobId;

    public JobLog(Path file, String jobId) { this.file = file; this.jobId = jobId; }

    public synchronized void log(String stage, String level, String message) {
        LOG.info("job={} stage={} level={} msg={}", jobId, stage, level, message);
        try {
            Files.createDirectories(file.getParent());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ts", Instant.now().toString());
            m.put("job", jobId);
            m.put("stage", stage);
            m.put("level", level);
            m.put("message", message);
            Files.writeString(file, Json.COMPACT.writeValueAsString(m) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) { LOG.warn("Could not write job log for {}: {}", jobId, e.toString()); }
    }

    public void info(String stage, String message) { log(stage, "INFO", message); }
    public void warn(String stage, String message) { log(stage, "WARN", message); }
}
