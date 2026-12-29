package com.stockpilot.service;

import com.stockpilot.dto.WarehouseOccupancyDto;
import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.MovementType;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StockService {

    private final StockBalanceRepository stockBalanceRepository;
    private final StockMovementRepository stockMovementRepository;
    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;
    private final StorageZoneRepository storageZoneRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<StockBalance> findAllBalances() {
        return stockBalanceRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<StockMovement> findAllMovements() {
        return stockMovementRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public List<StockMovement> findRecentMovements() {
        return stockMovementRepository.findTop10ByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public List<StockBalance> getLowStockBalances() {
        return stockBalanceRepository.findLowStockBalances();
    }

    @Transactional(readOnly = true)
    public List<Product> getLowStockProducts() {
        return productRepository.findByActiveTrue().stream()
                .filter(product -> stockBalanceRepository.sumAvailableQuantityByProductId(product.getId()) <= product.getMinStockLevel())
                .toList();
    }

    @Transactional(readOnly = true)
    public java.util.Set<Long> getLowStockProductIds() {
        return getLowStockProducts().stream()
                .map(Product::getId)
                .collect(java.util.stream.Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public List<WarehouseOccupancyDto> getWarehouseOccupancySummaries() {
        return warehouseRepository.findByActiveTrue().stream()
                .map(wh -> {
                    List<StockBalance> balances = stockBalanceRepository.findByWarehouseId(wh.getId());
                    java.util.Map<String, Long> byUnit = new java.util.LinkedHashMap<>();
                    for (StockBalance sb : balances) {
                        long qty = sb.getQuantity() != null ? sb.getQuantity() : 0;
                        if (qty > 0) {
                            String unitCode = (sb.getProduct() != null && sb.getProduct().getUnit() != null)
                                    ? sb.getProduct().getUnit().getCode()
                                    : "BİRİM";
                            byUnit.merge(unitCode, qty, Long::sum);
                        }
                    }
                    String unitBreakdown = byUnit.isEmpty()
                            ? "Stok yok"
                            : byUnit.entrySet().stream()
                                    .map(e -> e.getValue() + " " + e.getKey())
                                    .collect(java.util.stream.Collectors.joining(", "));
                    boolean capacityDefined = wh.getCapacity() != null && wh.getCapacity() > 0;
                    return new WarehouseOccupancyDto(
                            wh.getId(), wh.getCode(), wh.getName(), wh.getCapacity(),
                            capacityDefined, unitBreakdown);
                })
                .toList();
    }

    @Transactional
    public StockMovement recordManualMovement(Long productId, Long warehouseId, Long zoneId,
                                              MovementType movementType, int quantity, String note,
                                              String actorUsername) {
        if (movementType == null) {
            throw new BusinessRuleException("Hareket tipi belirtilmelidir.");
        }
        if (movementType == MovementType.ADJUSTMENT && quantity == 0) {
            throw new BusinessRuleException("Düzeltme (ADJUSTMENT) miktarı sıfır olamaz.");
        }
        if (quantity == Integer.MIN_VALUE) {
            throw new BusinessRuleException("Geçersiz stok miktarı.");
        }
        if (movementType != MovementType.ADJUSTMENT && quantity <= 0) {
            throw new BusinessRuleException("Miktar sıfırdan büyük olmalıdır.");
        }

        Product product = getActiveProduct(productId);
        Warehouse warehouse = getActiveWarehouse(warehouseId);
        StorageZone zone = getActiveZoneInWarehouse(zoneId, warehouseId);
        User actor = getActor(actorUsername);

        StockBalance balance = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(productId, warehouseId, zoneId)
                .orElseGet(() -> createEmptyBalance(product, warehouse, zone));

        int delta;
        if (movementType == MovementType.OUT || movementType == MovementType.TRANSFER_OUT) {
            if (balance.getAvailableQuantity() < quantity) {
                throw new BusinessRuleException("Yetersiz kullanılabilir stok. Mevcut kullanılabilir: "
                        + balance.getAvailableQuantity() + ", istenen: " + quantity);
            }
            delta = -quantity;
        } else if (movementType == MovementType.ADJUSTMENT) {
            if (quantity < 0 && balance.getAvailableQuantity() < Math.abs((long) quantity)) {
                throw new BusinessRuleException("Stok azaltma işlemi için yetersiz kullanılabilir stok. Mevcut: "
                        + balance.getAvailableQuantity());
            }
            delta = quantity;
        } else {
            delta = quantity;
        }

        long updatedQuantity = (long) balance.getQuantity() + delta;
        if (updatedQuantity > Integer.MAX_VALUE || updatedQuantity < 0) {
            throw new BusinessRuleException("Stok miktarı geçerli sınırları aşıyor.");
        }
        balance.setQuantity((int) updatedQuantity);
        balance.setUpdatedAt(LocalDateTime.now());
        stockBalanceRepository.save(balance);

        StockMovement movement = new StockMovement();
        movement.setProduct(product);
        movement.setWarehouse(warehouse);
        movement.setZone(zone);
        movement.setMovementType(movementType);
        movement.setQuantity(movementType == MovementType.ADJUSTMENT ? quantity : Math.abs(quantity));
        movement.setReferenceType("MANUAL");
        movement.setNote(note);
        movement.setCreatedBy(actor);
        movement.setCreatedAt(LocalDateTime.now());
        StockMovement savedMovement = stockMovementRepository.save(movement);

        auditLogService.log(actor.getUsername(), "STOCK_MOVEMENT_" + movementType.name(), "StockMovement",
                savedMovement.getId(),
                String.format("%s | %s/%s | Miktar: %d | %s",
                        product.getSku(), warehouse.getCode(), zone.getZoneCode(), quantity, note != null ? note : ""));
        return savedMovement;
    }

    @Transactional
    public void transferStock(Long productId, Long sourceWarehouseId, Long sourceZoneId,
                              Long targetWarehouseId, Long targetZoneId, int quantity,
                              String note, String actorUsername) {
        if (quantity <= 0) {
            throw new BusinessRuleException("Transfer miktarı sıfırdan büyük olmalıdır.");
        }
        if (sourceWarehouseId.equals(targetWarehouseId) && sourceZoneId.equals(targetZoneId)) {
            throw new BusinessRuleException("Kaynak ve hedef depo/bölge aynı olamaz.");
        }

        Product product = getActiveProduct(productId);
        Warehouse sourceWh = getActiveWarehouse(sourceWarehouseId);
        StorageZone sourceZone = getActiveZoneInWarehouse(sourceZoneId, sourceWarehouseId);
        Warehouse targetWh = getActiveWarehouse(targetWarehouseId);
        StorageZone targetZone = getActiveZoneInWarehouse(targetZoneId, targetWarehouseId);
        User actor = getActor(actorUsername);

        StockBalance sourceBalance = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(productId, sourceWarehouseId, sourceZoneId)
                .orElseThrow(() -> new BusinessRuleException("Kaynak depo/bölgede bu ürün için stok bakiyesi bulunamadı."));

        if (sourceBalance.getAvailableQuantity() < quantity) {
            throw new BusinessRuleException("Kaynak bölgede yetersiz kullanılabilir stok. Mevcut: "
                    + sourceBalance.getAvailableQuantity() + ", istenen: " + quantity);
        }

        sourceBalance.setQuantity(sourceBalance.getQuantity() - quantity);
        sourceBalance.setUpdatedAt(LocalDateTime.now());
        stockBalanceRepository.save(sourceBalance);

        StockBalance targetBalance = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(productId, targetWarehouseId, targetZoneId)
                .orElseGet(() -> createEmptyBalance(product, targetWh, targetZone));
        long targetUpdated = (long) targetBalance.getQuantity() + quantity;
        if (targetUpdated > Integer.MAX_VALUE) {
            throw new BusinessRuleException("Hedef stok miktarı maksimum sınırı aşıyor.");
        }
        targetBalance.setQuantity((int) targetUpdated);
        targetBalance.setUpdatedAt(LocalDateTime.now());
        stockBalanceRepository.save(targetBalance);

        LocalDateTime now = LocalDateTime.now();

        StockMovement outMov = new StockMovement();
        outMov.setProduct(product);
        outMov.setWarehouse(sourceWh);
        outMov.setZone(sourceZone);
        outMov.setMovementType(MovementType.TRANSFER_OUT);
        outMov.setQuantity(quantity);
        outMov.setReferenceType("TRANSFER");
        outMov.setNote(note);
        outMov.setCreatedBy(actor);
        outMov.setCreatedAt(now);
        stockMovementRepository.save(outMov);

        StockMovement inMov = new StockMovement();
        inMov.setProduct(product);
        inMov.setWarehouse(targetWh);
        inMov.setZone(targetZone);
        inMov.setMovementType(MovementType.TRANSFER_IN);
        inMov.setQuantity(quantity);
        inMov.setReferenceType("TRANSFER");
        inMov.setNote(note);
        inMov.setCreatedBy(actor);
        inMov.setCreatedAt(now);
        stockMovementRepository.save(inMov);

        auditLogService.log(actor.getUsername(), "STOCK_TRANSFER", "StockMovement", outMov.getId(),
                String.format("%s | %s/%s -> %s/%s | Miktar: %d",
                        product.getSku(), sourceWh.getCode(), sourceZone.getZoneCode(),
                        targetWh.getCode(), targetZone.getZoneCode(), quantity));
    }

    private Product getActiveProduct(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new BusinessRuleException("Ürün bulunamadı: " + productId));
        if (!product.isActive()) {
            throw new BusinessRuleException("Pasif ürün üzerinde stok işlemi yapılamaz: " + product.getSku());
        }
        return product;
    }

    private Warehouse getActiveWarehouse(Long warehouseId) {
        Warehouse warehouse = warehouseRepository.findById(warehouseId)
                .orElseThrow(() -> new BusinessRuleException("Depo bulunamadı: " + warehouseId));
        if (!warehouse.isActive()) {
            throw new BusinessRuleException("Pasif depo üzerinde stok işlemi yapılamaz: " + warehouse.getCode());
        }
        return warehouse;
    }

    private StorageZone getActiveZoneInWarehouse(Long zoneId, Long warehouseId) {
        StorageZone zone = storageZoneRepository.findById(zoneId)
                .orElseThrow(() -> new BusinessRuleException("Raf/Bölge bulunamadı: " + zoneId));
        if (!zone.isActive()) {
            throw new BusinessRuleException("Pasif bölge üzerinde stok işlemi yapılamaz: " + zone.getZoneCode());
        }
        if (!zone.getWarehouse().getId().equals(warehouseId)) {
            throw new BusinessRuleException("Seçilen bölge belirtilen depoya ait değil.");
        }
        return zone;
    }

    private User getActor(String actorUsername) {
        return userRepository.findByUsername(actorUsername)
                .orElseThrow(() -> new BusinessRuleException("İşlemi yapan kullanıcı bulunamadı: " + actorUsername));
    }

    private StockBalance createEmptyBalance(Product product, Warehouse warehouse, StorageZone zone) {
        StockBalance balance = new StockBalance();
        balance.setProduct(product);
        balance.setWarehouse(warehouse);
        balance.setZone(zone);
        balance.setQuantity(0);
        balance.setReservedQuantity(0);
        balance.setUpdatedAt(LocalDateTime.now());
        return balance;
    }
}
