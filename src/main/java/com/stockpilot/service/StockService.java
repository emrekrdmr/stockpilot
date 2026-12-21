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
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StockService {

    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final StockRepository stockRepository;
    private final StockMovementRepository stockMovementRepository;

    public StockService(
            WarehouseRepository warehouseRepository,
            ProductRepository productRepository,
            StockRepository stockRepository,
            StockMovementRepository stockMovementRepository) {
        this.warehouseRepository = warehouseRepository;
        this.productRepository = productRepository;
        this.stockRepository = stockRepository;
        this.stockMovementRepository = stockMovementRepository;
    }

    public List<Warehouse> getAllWarehouses() {
        return warehouseRepository.findAll();
    }

    public List<Product> getAllProducts() {
        return productRepository.findAll();
    }

    public List<Stock> getAllStocks() {
        return stockRepository.findAllByOrderByWarehouseNameAscProductNameAsc();
    }

    public List<StockMovement> getRecentMovements() {
        return stockMovementRepository.findAllByOrderByTimestampDesc();
    }

    @Transactional
    public Warehouse addWarehouse(String name, String location) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Depo adı boş olamaz.");
        }
        if (location == null || location.isBlank()) {
            throw new IllegalArgumentException("Depo konumu boş olamaz.");
        }
        Warehouse warehouse = new Warehouse(name.trim(), location.trim());
        return warehouseRepository.save(warehouse);
    }

    @Transactional
    public Product addProduct(String sku, String name, BigDecimal price) {
        if (sku == null || sku.isBlank()) {
            throw new IllegalArgumentException("Ürün SKU kodu boş olamaz.");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Ürün adı boş olamaz.");
        }
        if (price == null || price.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Ürün fiyatı negatif olamaz.");
        }
        String normalizedSku = sku.trim().toUpperCase();
        if (productRepository.existsBySkuIgnoreCase(normalizedSku)) {
            throw new IllegalArgumentException("Bu SKU koduna sahip bir ürün zaten mevcut: " + normalizedSku);
        }
        Product product = new Product(normalizedSku, name.trim(), price);
        return productRepository.save(product);
    }

    @Transactional
    public StockMovement stockIn(Long warehouseId, Long productId, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Stok giriş miktarı 0 veya negatif olamaz.");
        }

        Warehouse warehouse = findWarehouseOrThrow(warehouseId, "Hedef depo bulunamadı.");
        Product product = findProductOrThrow(productId);

        Stock stock = stockRepository
                .findByWarehouseIdAndProductId(warehouse.getId(), product.getId())
                .orElseGet(() -> new Stock(warehouse, product, 0));

        stock.setQuantity(stock.getQuantity() + quantity);
        stockRepository.save(stock);

        StockMovement movement = new StockMovement(
                null,
                warehouse,
                product,
                quantity,
                MovementType.IN,
                LocalDateTime.now()
        );
        return stockMovementRepository.save(movement);
    }

    @Transactional
    public StockMovement removeStock(Long warehouseId, Long productId, Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException("Stok çıkış miktarı 0 veya negatif olamaz.");
        }

        Warehouse warehouse = findWarehouseOrThrow(warehouseId, "Kaynak depo bulunamadı.");
        Product product = findProductOrThrow(productId);

        Stock stock = stockRepository
                .findByWarehouseIdAndProductId(warehouse.getId(), product.getId())
                .orElse(null);

        int availableQuantity = stock != null ? stock.getQuantity() : 0;
        if (availableQuantity < quantity) {
            throw new InsufficientStockException(
                    String.format(
                            "Yetersiz stok! '%s' deposunda '%s' ürününden yalnızca %d adet var (istenen: %d).",
                            warehouse.getName(),
                            product.getName(),
                            availableQuantity,
                            quantity
                    )
            );
        }

        stock.setQuantity(availableQuantity - quantity);
        stockRepository.save(stock);

        StockMovement movement = new StockMovement(
                warehouse,
                null,
                product,
                quantity,
                MovementType.OUT,
                LocalDateTime.now()
        );
        return stockMovementRepository.save(movement);
    }

    @Transactional
    public StockMovement transferStock(Long sourceWarehouseId, Long targetWarehouseId, Long productId, int quantity) {
        // Kural 1: Transfer miktarı 0 veya negatif olamaz.
        if (quantity <= 0) {
            throw new IllegalArgumentException("Transfer miktarı 0 veya negatif olamaz.");
        }

        // Kural 2: Kaynak depo ve hedef depo aynı olamaz.
        if (sourceWarehouseId == null || targetWarehouseId == null) {
            throw new IllegalArgumentException("Kaynak ve hedef depo seçilmelidir.");
        }
        if (sourceWarehouseId.equals(targetWarehouseId)) {
            throw new IllegalArgumentException("Kaynak depo ve hedef depo aynı olamaz.");
        }

        Warehouse sourceWarehouse = findWarehouseOrThrow(sourceWarehouseId, "Kaynak depo bulunamadı.");
        Warehouse targetWarehouse = findWarehouseOrThrow(targetWarehouseId, "Hedef depo bulunamadı.");
        Product product = findProductOrThrow(productId);

        // Kural 3: Kaynak depoda istenen miktarda stok yoksa işlem reddedilmeli.
        Stock sourceStock = stockRepository
                .findByWarehouseIdAndProductId(sourceWarehouse.getId(), product.getId())
                .orElse(null);

        int availableQuantity = sourceStock != null ? sourceStock.getQuantity() : 0;
        if (availableQuantity < quantity) {
            throw new InsufficientStockException(
                    String.format(
                            "Yetersiz stok! '%s' deposunda '%s' ürününden yalnızca %d adet var (istenen: %d).",
                            sourceWarehouse.getName(),
                            product.getName(),
                            availableQuantity,
                            quantity
                    )
            );
        }

        // Kural 4: Kaynak stok azaltılır, hedef stok artırılır ve TRANSFER hareketi kaydedilir.
        sourceStock.setQuantity(availableQuantity - quantity);
        stockRepository.save(sourceStock);

        Stock targetStock = stockRepository
                .findByWarehouseIdAndProductId(targetWarehouse.getId(), product.getId())
                .orElseGet(() -> new Stock(targetWarehouse, product, 0));

        targetStock.setQuantity(targetStock.getQuantity() + quantity);
        stockRepository.save(targetStock);

        StockMovement movement = new StockMovement(
                sourceWarehouse,
                targetWarehouse,
                product,
                quantity,
                MovementType.TRANSFER,
                LocalDateTime.now()
        );
        return stockMovementRepository.save(movement);
    }

    private Warehouse findWarehouseOrThrow(Long warehouseId, String notFoundMessage) {
        if (warehouseId == null) {
            throw new IllegalArgumentException(notFoundMessage);
        }
        return warehouseRepository.findById(warehouseId)
                .orElseThrow(() -> new IllegalArgumentException(notFoundMessage));
    }

    private Product findProductOrThrow(Long productId) {
        if (productId == null) {
            throw new IllegalArgumentException("Ürün seçilmelidir.");
        }
        return productRepository.findById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Ürün bulunamadı."));
    }
}
