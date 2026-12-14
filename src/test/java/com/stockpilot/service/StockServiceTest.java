package com.stockpilot.service;

import com.stockpilot.exception.InsufficientStockException;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.Product;
import com.stockpilot.model.Stock;
import com.stockpilot.model.StockMovement;
import com.stockpilot.model.Warehouse;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.StockMovementRepository;
import com.stockpilot.repository.StockRepository;
import com.stockpilot.repository.WarehouseRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class StockServiceTest {

    @Autowired
    private StockService stockService;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private StockRepository stockRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    @Test
    void dataInitializerSeedsWarehousesAndProducts() {
        assertThat(warehouseRepository.findAll())
                .extracting(Warehouse::getName)
                .contains("Merkez Depo", "Şube Depo");

        assertThat(productRepository.findAll()).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void stockInIncreasesQuantityAndCreatesInMovement() {
        Warehouse warehouse = stockService.addWarehouse("Test Depo", "İzmir");
        Product product = stockService.addProduct("TST-001", "Test Ürün", new BigDecimal("150.00"));

        StockMovement movement = stockService.stockIn(warehouse.getId(), product.getId(), 25);

        Stock stock = stockRepository.findByWarehouseIdAndProductId(warehouse.getId(), product.getId()).orElseThrow();
        assertThat(stock.getQuantity()).isEqualTo(25);
        assertThat(movement.getMovementType()).isEqualTo(MovementType.IN);
        assertThat(movement.getSourceWarehouse()).isNull();
        assertThat(movement.getTargetWarehouse().getId()).isEqualTo(warehouse.getId());
    }

    @Test
    void transferRejectsZeroOrNegativeQuantity() {
        Warehouse source = stockService.addWarehouse("Kaynak", "İstanbul");
        Warehouse target = stockService.addWarehouse("Hedef", "Ankara");
        Product product = stockService.addProduct("TST-002", "Ürün 2", new BigDecimal("100.00"));

        assertThatThrownBy(() -> stockService.transferStock(source.getId(), target.getId(), product.getId(), 0))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> stockService.transferStock(source.getId(), target.getId(), product.getId(), -5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void transferRejectsSameSourceAndTargetWarehouse() {
        Warehouse warehouse = stockService.addWarehouse("Aynı Depo", "Bursa");
        Product product = stockService.addProduct("TST-003", "Ürün 3", new BigDecimal("100.00"));
        stockService.stockIn(warehouse.getId(), product.getId(), 10);

        assertThatThrownBy(() -> stockService.transferStock(warehouse.getId(), warehouse.getId(), product.getId(), 5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void transferRejectsInsufficientStock() {
        Warehouse source = stockService.addWarehouse("Kaynak 2", "İstanbul");
        Warehouse target = stockService.addWarehouse("Hedef 2", "Ankara");
        Product product = stockService.addProduct("TST-004", "Ürün 4", new BigDecimal("200.00"));
        stockService.stockIn(source.getId(), product.getId(), 5);

        assertThatThrownBy(() -> stockService.transferStock(source.getId(), target.getId(), product.getId(), 10))
                .isInstanceOf(InsufficientStockException.class);
    }

    @Test
    void transferMovesStockAndLogsTransferMovement() {
        Warehouse source = stockService.addWarehouse("Kaynak 3", "İstanbul");
        Warehouse target = stockService.addWarehouse("Hedef 3", "Ankara");
        Product product = stockService.addProduct("TST-005", "Ürün 5", new BigDecimal("300.00"));
        stockService.stockIn(source.getId(), product.getId(), 30);

        StockMovement movement = stockService.transferStock(source.getId(), target.getId(), product.getId(), 12);

        Stock sourceStock = stockRepository.findByWarehouseIdAndProductId(source.getId(), product.getId()).orElseThrow();
        Stock targetStock = stockRepository.findByWarehouseIdAndProductId(target.getId(), product.getId()).orElseThrow();

        assertThat(sourceStock.getQuantity()).isEqualTo(18);
        assertThat(targetStock.getQuantity()).isEqualTo(12);
        assertThat(movement.getMovementType()).isEqualTo(MovementType.TRANSFER);
        assertThat(movement.getSourceWarehouse().getId()).isEqualTo(source.getId());
        assertThat(movement.getTargetWarehouse().getId()).isEqualTo(target.getId());
        assertThat(stockMovementRepository.findById(movement.getId())).isPresent();
    }
}
