package com.stockpilot.repository;

import com.stockpilot.entity.PurchaseOrder;
import com.stockpilot.entity.enums.PurchaseOrderStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    Optional<PurchaseOrder> findByPoNumber(String poNumber);

    @EntityGraph(attributePaths = {"supplier", "warehouse", "createdBy", "approvedBy", "items"})
    List<PurchaseOrder> findAllByOrderByCreatedAtDesc();

    List<PurchaseOrder> findByStatusOrderByCreatedAtDesc(PurchaseOrderStatus status);

    long countByStatus(PurchaseOrderStatus status);

    boolean existsByWarehouseIdAndStatusIn(Long warehouseId, List<PurchaseOrderStatus> statuses);

    boolean existsByItemsZoneIdAndStatusIn(Long zoneId, List<PurchaseOrderStatus> statuses);

    boolean existsByItemsProductIdAndStatusIn(Long productId, List<PurchaseOrderStatus> statuses);

    boolean existsBySupplierIdAndStatusIn(Long supplierId, List<PurchaseOrderStatus> statuses);
}
