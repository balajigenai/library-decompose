package com.zolkric.jarreconstructor.worker;

import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import com.zolkric.jarreconstructor.job.domain.ReconstructionJob;
import com.zolkric.jarreconstructor.job.repository.JobRepository;
import com.zolkric.jarreconstructor.job.service.JobQueueService;
import com.zolkric.jarreconstructor.storage.StorageService;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Polls the queue, runs at most {@code worker.concurrency} jobs at once, heartbeats leases, recovers and cleans up. */
@Component
@ConditionalOnExpression("'${jarrecon.mode}' != 'api'")
public class WorkerService {
    private static final Logger LOG = LoggerFactory.getLogger(WorkerService.class);

    private final JobQueueService queue;
    private final JobProcessor processor;
    private final JobRepository jobs;
    private final StorageService storage;
    private final JarReconProperties props;
    private final String workerId = "worker-" + UUID.randomUUID().toString().substring(0, 8);
    private final ThreadPoolExecutor pool;
    private final Map<UUID, Boolean> active = new ConcurrentHashMap<>();

    public WorkerService(JobQueueService queue, JobProcessor processor, JobRepository jobs, StorageService storage, JarReconProperties props) {
        this.queue = queue; this.processor = processor; this.jobs = jobs; this.storage = storage; this.props = props;
        int n = Math.max(1, props.worker().concurrency());
        this.pool = new ThreadPoolExecutor(n, n, 0, TimeUnit.SECONDS, new SynchronousQueue<>(),
                r -> { Thread t = new Thread(r, "jarrecon-job"); t.setDaemon(false); return t; });
    }

    @Scheduled(fixedDelayString = "${jarrecon.worker.poll-interval-ms}")
    public void poll() {
        while (active.size() < pool.getMaximumPoolSize()) {
            UUID id;
            try {
                id = queue.claimNext(workerId).orElse(null);
            } catch (RuntimeException e) {
                LOG.warn("Queue poll failed: {}", e.toString());
                return;
            }
            if (id == null) return;
            active.put(id, Boolean.TRUE);
            try {
                pool.execute(() -> {
                    try { processor.process(id); }
                    finally { active.remove(id); queue.release(id); }
                });
            } catch (RejectedExecutionException e) {
                active.remove(id);
                return;
            }
        }
    }

    @Scheduled(fixedDelayString = "${jarrecon.worker.heartbeat-ms}")
    public void heartbeat() {
        for (UUID id : active.keySet()) {
            try { queue.heartbeat(id, workerId); } catch (RuntimeException e) { LOG.warn("Heartbeat failed for {}: {}", id, e.toString()); }
        }
    }

    @Scheduled(fixedDelayString = "${jarrecon.worker.recovery-interval-ms}")
    public void recover() {
        try { queue.recoverExpired(); } catch (RuntimeException e) { LOG.warn("Recovery failed: {}", e.toString()); }
    }

    /** Removes workspaces of jobs whose download window has closed. */
    @Scheduled(fixedDelayString = "${jarrecon.worker.cleanup-interval-ms}", initialDelayString = "${jarrecon.worker.cleanup-interval-ms}")
    public void cleanup() {
        Instant cutoff = Instant.now().minus(Duration.ofHours(props.download().retentionHours()));
        for (ReconstructionJob j : jobs.findByCompletedAtBefore(cutoff)) {
            try { storage.deleteJob(j.jobId); } catch (Exception e) { LOG.warn("Cleanup of {} failed: {}", j.jobId, e.toString()); }
        }
    }

    @PreDestroy
    void shutdown() { pool.shutdown(); }
}
