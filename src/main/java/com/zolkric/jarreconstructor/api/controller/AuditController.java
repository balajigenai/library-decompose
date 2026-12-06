package com.zolkric.jarreconstructor.api.controller;

import com.zolkric.jarreconstructor.api.response.AuditItem;
import com.zolkric.jarreconstructor.api.response.PageResponse;
import com.zolkric.jarreconstructor.audit.AuditEvent;
import com.zolkric.jarreconstructor.audit.AuditEventRepository;
import com.zolkric.jarreconstructor.security.OwnerResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only view of the caller's own audit events, newest first. Optionally limited to one job (also after the job was deleted). */
@RestController
@RequestMapping("/api/v1/audit")
@ConditionalOnExpression("'${jarrecon.mode}' != 'worker'")
public class AuditController {
    private final AuditEventRepository repo;
    private final OwnerResolver owners;

    public AuditController(AuditEventRepository repo, OwnerResolver owners) { this.repo = repo; this.owners = owners; }

    @GetMapping
    public PageResponse<AuditItem> list(@RequestParam(required = false) String jobId, @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "50") int size, HttpServletRequest req) {
        String owner = owners.resolve(req);
        PageRequest pr = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200));
        Page<AuditEvent> p = jobId == null || jobId.isBlank()
                ? repo.findByOwnerIdOrderByCreatedAtDesc(owner, pr)
                : repo.findByOwnerIdAndJobPublicIdOrderByCreatedAtDesc(owner, jobId.trim(), pr);
        List<AuditItem> items = p.getContent().stream().map(e -> new AuditItem(e.event, e.jobPublicId, e.detail, e.createdAt)).toList();
        return new PageResponse<>(items, p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages());
    }
}
