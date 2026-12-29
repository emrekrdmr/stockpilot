package com.stockpilot.repository;

import com.stockpilot.entity.SalesOrder;
import com.stockpilot.entity.enums.SalesOrderStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {

    Optional<SalesOrder> findBySoNumber(String soNumber);

    @EntityGraph(attributePaths = {"customer", "warehouse", "createdBy", "approvedBy", "items"})
    List<SalesOrder> findAllByOrderByCreatedAtDesc();

    List<SalesOrder> findByStatusOrderByCreatedAtDesc(SalesOrderStatus status);

    long countByStatus(SalesOrderStatus status);

    boolean existsByWarehouseIdAndStatusIn(Long warehouseId, List<SalesOrderStatus> statuses);

    boolean existsByItemsZoneIdAndStatusIn(Long zoneId, List<SalesOrderStatus> statuses);

    boolean existsByItemsProductIdAndStatusIn(Long productId, List<SalesOrderStatus> statuses);

    boolean existsByCustomerIdAndStatusIn(Long customerId, List<SalesOrderStatus> statuses);
}
