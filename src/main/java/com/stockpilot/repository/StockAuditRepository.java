package com.stockpilot.repository;

import com.stockpilot.model.StockAudit;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockAuditRepository extends JpaRepository<StockAudit, Long> {
    List<StockAudit> findAllByOrderByAuditDateDesc();
}
