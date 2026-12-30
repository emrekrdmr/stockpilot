package com.stockpilot.repository;

import com.stockpilot.entity.StockBalance;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface StockBalanceRepository extends JpaRepository<StockBalance, Long> {

    @Override
    @EntityGraph(attributePaths = {"product", "product.unit", "warehouse", "zone"})
    List<StockBalance> findAll();

    Optional<StockBalance> findByProductIdAndWarehouseIdAndZoneId(Long productId, Long warehouseId, Long zoneId);

    List<StockBalance> findByWarehouseId(Long warehouseId);

    List<StockBalance> findByZoneId(Long zoneId);

    List<StockBalance> findByProductId(Long productId);

    @Query("SELECT COALESCE(SUM(sb.quantity), 0) FROM StockBalance sb")
    long sumTotalQuantity();

    @Query("SELECT COALESCE(SUM(sb.quantity - sb.reservedQuantity), 0) FROM StockBalance sb WHERE sb.product.id = :productId")
    long sumAvailableQuantityByProductId(Long productId);

    @Query("SELECT sb FROM StockBalance sb WHERE (sb.quantity - sb.reservedQuantity) <= sb.product.minStockLevel")
    List<StockBalance> findLowStockBalances();
}
