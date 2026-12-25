package com.stockpilot.repository;

import com.stockpilot.entity.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    List<AuditLog> findAllByOrderByCreatedAtDesc();

    List<AuditLog> findTop20ByOrderByCreatedAtDesc();

    List<AuditLog> findByActorUsernameOrderByCreatedAtDesc(String actorUsername);
}
