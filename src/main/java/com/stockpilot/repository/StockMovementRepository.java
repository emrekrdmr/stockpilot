package com.stockpilot.repository;

import com.stockpilot.entity.StockMovement;
import com.stockpilot.entity.enums.MovementType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    @EntityGraph(attributePaths = {"product", "product.unit", "warehouse", "zone", "createdBy"})
    List<StockMovement> findTop10ByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = {"product", "product.unit", "warehouse", "zone", "createdBy"})
    List<StockMovement> findAllByOrderByCreatedAtDesc();

    List<StockMovement> findByProductIdOrderByCreatedAtDesc(Long productId);

    List<StockMovement> findByWarehouseIdOrderByCreatedAtDesc(Long warehouseId);

    List<StockMovement> findByMovementTypeOrderByCreatedAtDesc(MovementType movementType);

    boolean existsByProductId(Long productId);
}
