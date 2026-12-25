package com.stockpilot.repository;

import com.stockpilot.entity.StorageZone;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StorageZoneRepository extends JpaRepository<StorageZone, Long> {

    @Override
    @EntityGraph(attributePaths = {"warehouse"})
    List<StorageZone> findAll();

    List<StorageZone> findByWarehouseId(Long warehouseId);

    List<StorageZone> findByWarehouseIdAndActiveTrue(Long warehouseId);

    @EntityGraph(attributePaths = {"warehouse"})
    List<StorageZone> findByActiveTrue();

    Optional<StorageZone> findByWarehouseIdAndZoneCode(Long warehouseId, String zoneCode);
}
