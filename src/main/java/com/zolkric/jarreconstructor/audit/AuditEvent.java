package com.zolkric.jarreconstructor.audit;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_event")
public class AuditEvent {
    @Id public UUID id;
    public String ownerId;
    public String jobPublicId;
    public String event;
    @Column(columnDefinition = "text") public String detail;
    public Instant createdAt;
}
