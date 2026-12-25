package com.stockpilot.repository;

import com.stockpilot.entity.Shipment;
import com.stockpilot.entity.enums.ShipmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    Optional<Shipment> findByShipmentNo(String shipmentNo);

    Optional<Shipment> findBySalesOrderId(Long salesOrderId);

    List<Shipment> findByStatus(ShipmentStatus status);

    long countByStatus(ShipmentStatus status);
}
