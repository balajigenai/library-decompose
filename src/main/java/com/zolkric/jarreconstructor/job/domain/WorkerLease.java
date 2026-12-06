package com.zolkric.jarreconstructor.job.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "worker_lease")
public class WorkerLease {
    @Id public UUID id;
    public UUID jobId;
    public String workerId;
    public Instant leaseExpiresAt;
    public Instant heartbeatAt;
    public Instant claimedAt;
}
