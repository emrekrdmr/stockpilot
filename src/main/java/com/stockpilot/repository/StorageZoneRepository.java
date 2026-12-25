package com.stockpilot.repository;

import com.stockpilot.entity.StorageZone;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StorageZoneRepository extends JpaRepository<StorageZone, Long> {

    List<StorageZone> findByWarehouseId(Long warehouseId);

    List<StorageZone> findByWarehouseIdAndActiveTrue(Long warehouseId);

    List<StorageZone> findByActiveTrue();

    Optional<StorageZone> findByWarehouseIdAndZoneCode(Long warehouseId, String zoneCode);
}
