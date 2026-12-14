package com.stockpilot.repository;

import com.stockpilot.model.Stock;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockRepository extends JpaRepository<Stock, Long> {
    Optional<Stock> findByWarehouseIdAndProductId(Long warehouseId, Long productId);
    List<Stock> findAllByOrderByWarehouseNameAscProductNameAsc();
}
