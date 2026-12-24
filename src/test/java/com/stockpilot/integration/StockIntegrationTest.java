package com.stockpilot.integration;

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
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
class StockIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private StockRepository stockRepository;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    @Test
    void postStockInUpdatesH2StockAndCreatesInMovement() throws Exception {
        Warehouse warehouse = warehouseRepository.save(new Warehouse("Entegrasyon Depo", "İzmir"));
        Product product = productRepository.save(new Product("INT-1001", "Entegrasyon Ürün", new BigDecimal("199.90")));

        long initialMovementCount = stockMovementRepository.count();

        mockMvc.perform(post("/stocks/in")
                        .with(csrf())
                        .param("warehouseId", warehouse.getId().toString())
                        .param("productId", product.getId().toString())
                        .param("quantity", "35"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attributeExists("successMessage"));

        Stock savedStock = stockRepository.findByWarehouseIdAndProductId(warehouse.getId(), product.getId())
                .orElseThrow();
        assertThat(savedStock.getQuantity()).isEqualTo(35);

        assertThat(stockMovementRepository.count()).isEqualTo(initialMovementCount + 1);
        StockMovement latestMovement = stockMovementRepository.findAllByOrderByTimestampDesc().getFirst();
        assertThat(latestMovement.getMovementType()).isEqualTo(MovementType.IN);
        assertThat(latestMovement.getSourceWarehouse()).isNull();
        assertThat(latestMovement.getTargetWarehouse().getId()).isEqualTo(warehouse.getId());
        assertThat(latestMovement.getProduct().getId()).isEqualTo(product.getId());
        assertThat(latestMovement.getQuantity()).isEqualTo(35);
    }

    @Test
    void postTransferUpdatesBothWarehousesInH2Database() throws Exception {
        Warehouse source = warehouseRepository.save(new Warehouse("Kaynak Entegrasyon", "İstanbul"));
        Warehouse target = warehouseRepository.save(new Warehouse("Hedef Entegrasyon", "Bursa"));
        Product product = productRepository.save(new Product("INT-1002", "Transfer Ürün", new BigDecimal("450.00")));

        stockRepository.save(new Stock(source, product, 50));
        stockRepository.save(new Stock(target, product, 10));

        mockMvc.perform(post("/stocks/transfer")
                        .with(csrf())
                        .param("sourceWarehouseId", source.getId().toString())
                        .param("targetWarehouseId", target.getId().toString())
                        .param("productId", product.getId().toString())
                        .param("quantity", "20"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attributeExists("successMessage"));

        Stock updatedSource = stockRepository.findByWarehouseIdAndProductId(source.getId(), product.getId())
                .orElseThrow();
        Stock updatedTarget = stockRepository.findByWarehouseIdAndProductId(target.getId(), product.getId())
                .orElseThrow();

        assertThat(updatedSource.getQuantity()).isEqualTo(30);
        assertThat(updatedTarget.getQuantity()).isEqualTo(30);

        StockMovement latestMovement = stockMovementRepository.findAllByOrderByTimestampDesc().getFirst();
        assertThat(latestMovement.getMovementType()).isEqualTo(MovementType.TRANSFER);
        assertThat(latestMovement.getSourceWarehouse().getId()).isEqualTo(source.getId());
        assertThat(latestMovement.getTargetWarehouse().getId()).isEqualTo(target.getId());
        assertThat(latestMovement.getQuantity()).isEqualTo(20);
    }

    @Test
    void postTransferWithInsufficientStockRollsBackAndSetsErrorFlashAttribute() throws Exception {
        Warehouse source = warehouseRepository.save(new Warehouse("Yetersiz Kaynak", "Antalya"));
        Warehouse target = warehouseRepository.save(new Warehouse("Hedef Depo 2", "Adana"));
        Product product = productRepository.save(new Product("INT-1003", "Kısıtlı Ürün", new BigDecimal("99.00")));

        stockRepository.save(new Stock(source, product, 8));
        stockRepository.save(new Stock(target, product, 3));
        long initialMovementCount = stockMovementRepository.count();

        mockMvc.perform(post("/stocks/transfer")
                        .with(csrf())
                        .param("sourceWarehouseId", source.getId().toString())
                        .param("targetWarehouseId", target.getId().toString())
                        .param("productId", product.getId().toString())
                        .param("quantity", "25"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attributeExists("errorMessage"));

        Stock sourceAfter = stockRepository.findByWarehouseIdAndProductId(source.getId(), product.getId())
                .orElseThrow();
        Stock targetAfter = stockRepository.findByWarehouseIdAndProductId(target.getId(), product.getId())
                .orElseThrow();

        assertThat(sourceAfter.getQuantity()).isEqualTo(8);
        assertThat(targetAfter.getQuantity()).isEqualTo(3);
        assertThat(stockMovementRepository.count()).isEqualTo(initialMovementCount);
    }
}
