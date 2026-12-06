package com.zolkric.jarreconstructor.audit;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {
    Page<AuditEvent> findByOwnerIdOrderByCreatedAtDesc(String ownerId, Pageable pageable);
    Page<AuditEvent> findByOwnerIdAndJobPublicIdOrderByCreatedAtDesc(String ownerId, String jobPublicId, Pageable pageable);
}
