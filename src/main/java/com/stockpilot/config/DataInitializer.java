package com.stockpilot.config;

import com.stockpilot.model.Product;
import com.stockpilot.model.Warehouse;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.WarehouseRepository;
import com.stockpilot.service.StockService;
import java.math.BigDecimal;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements CommandLineRunner {

    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final StockService stockService;

    public DataInitializer(
            WarehouseRepository warehouseRepository,
            ProductRepository productRepository,
            StockService stockService) {
        this.warehouseRepository = warehouseRepository;
        this.productRepository = productRepository;
        this.stockService = stockService;
    }

    @Override
    public void run(String... args) {
        if (warehouseRepository.count() == 0 && productRepository.count() == 0) {
            Warehouse merkezDepo = stockService.addWarehouse("Merkez Depo", "İstanbul");
            Warehouse subeDepo = stockService.addWarehouse("Şube Depo", "Ankara");

            Product barkodOkuyucu = stockService.addProduct(
                    "SP-1001",
                    "Kablosuz Barkod Okuyucu",
                    new BigDecimal("2450.00")
            );
            Product etiketYazici = stockService.addProduct(
                    "SP-1002",
                    "Termal Etiket Yazıcı",
                    new BigDecimal("5800.00")
            );

            stockService.stockIn(merkezDepo.getId(), barkodOkuyucu.getId(), 50);
            stockService.stockIn(merkezDepo.getId(), etiketYazici.getId(), 20);
            stockService.stockIn(subeDepo.getId(), barkodOkuyucu.getId(), 10);
        }
    }
}
