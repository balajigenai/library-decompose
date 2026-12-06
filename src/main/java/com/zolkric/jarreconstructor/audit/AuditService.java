package com.zolkric.jarreconstructor.audit;

import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Durable audit trail (who did what to which job). A failure to write it is logged but never fails the request itself. */
@Service
public class AuditService {
    private static final Logger LOG = LoggerFactory.getLogger(AuditService.class);
    private final AuditEventRepository repo;

    public AuditService(AuditEventRepository repo) { this.repo = repo; }

    public void record(String owner, String jobPublicId, String event, String detail) {
        try {
            AuditEvent e = new AuditEvent();
            e.id = UUID.randomUUID();
            e.ownerId = owner;
            e.jobPublicId = jobPublicId;
            e.event = event;
            e.detail = detail != null && detail.length() > 2000 ? detail.substring(0, 2000) : detail;
            e.createdAt = Instant.now();
            repo.save(e);
        } catch (RuntimeException ex) {
            LOG.error("Could not write audit event {} for {}: {}", event, jobPublicId, ex.toString());
        }
    }
}
