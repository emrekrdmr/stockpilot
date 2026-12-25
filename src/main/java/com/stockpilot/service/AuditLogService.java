package com.stockpilot.service;

import com.stockpilot.entity.AuditLog;
import com.stockpilot.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    @Transactional
    public AuditLog log(String actorUsername, String action, String entityName, Long entityId, String details) {
        AuditLog entry = new AuditLog();
        entry.setActorUsername(actorUsername != null && !actorUsername.isBlank() ? actorUsername : "SYSTEM");
        entry.setAction(action);
        entry.setEntityName(entityName);
        entry.setEntityId(entityId);
        if (details != null && details.length() > 1000) {
            entry.setDetails(details.substring(0, 1000));
        } else {
            entry.setDetails(details);
        }
        entry.setCreatedAt(LocalDateTime.now());
        return auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public List<AuditLog> findAllDesc() {
        return auditLogRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public List<AuditLog> findRecent() {
        return auditLogRepository.findTop20ByOrderByCreatedAtDesc();
    }
}
