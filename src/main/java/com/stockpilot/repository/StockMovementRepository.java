package com.stockpilot.repository;

import com.stockpilot.entity.StockMovement;
import com.stockpilot.entity.enums.MovementType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    List<StockMovement> findTop10ByOrderByCreatedAtDesc();

    List<StockMovement> findAllByOrderByCreatedAtDesc();

    List<StockMovement> findByProductIdOrderByCreatedAtDesc(Long productId);

    List<StockMovement> findByWarehouseIdOrderByCreatedAtDesc(Long warehouseId);

    List<StockMovement> findByMovementTypeOrderByCreatedAtDesc(MovementType movementType);
}
