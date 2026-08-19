package com.securepay.service;

import com.securepay.domain.AuditLog;
import com.securepay.repository.AuditLogRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Append-only audit trail.
 *
 * Writes run in REQUIRES_NEW so that an audit record survives even if the
 * surrounding business transaction is later rolled back. A failed attempt is
 * exactly the kind of event a compliance reviewer needs to see.
 */
@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String action, String entityType, String entityId, String details) {
        String actor = currentUsername();
        repository.save(AuditLog.builder()
                .actor(actor)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .details(truncate(details))
                .build());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String actor, String action, String entityType,
                       String entityId, String details, String ip) {
        repository.save(AuditLog.builder()
                .actor(actor)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .details(truncate(details))
                .ipAddress(ip)
                .build());
    }

    private String currentUsername() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "system" : auth.getName();
    }

    private String truncate(String s) {
        if (s == null) return null;
        return s.length() > 1990 ? s.substring(0, 1990) : s;
    }
}
