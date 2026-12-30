package com.stockpilot.service;

import com.stockpilot.dto.OrderItemRequest;
import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.MovementType;
import com.stockpilot.entity.enums.PurchaseOrderStatus;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PurchaseOrderService {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SupplierRepository supplierRepository;
    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final StorageZoneRepository storageZoneRepository;
    private final StockBalanceRepository stockBalanceRepository;
    private final StockMovementRepository stockMovementRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<PurchaseOrder> findAll() {
        return purchaseOrderRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public PurchaseOrder findById(Long id) {
        return purchaseOrderRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException("Satın alma siparişi bulunamadı: " + id));
    }

    @Transactional
    public PurchaseOrder createPurchaseOrder(Long supplierId, Long warehouseId, List<OrderItemRequest> itemRequests,
                                             String actorUsername) {
        if (itemRequests == null || itemRequests.isEmpty()) {
            throw new BusinessRuleException("Satın alma siparişi en az bir kalem içermelidir.");
        }
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new BusinessRuleException("Tedarikçi bulunamadı: " + supplierId));
        if (!supplier.isActive()) {
            throw new BusinessRuleException("Pasif tedarikçi için sipariş oluşturulamaz: " + supplier.getName());
        }
        Warehouse warehouse = warehouseRepository.findById(warehouseId)
                .orElseThrow(() -> new BusinessRuleException("Depo bulunamadı: " + warehouseId));
        if (!warehouse.isActive()) {
            throw new BusinessRuleException("Pasif depo için sipariş oluşturulamaz: " + warehouse.getCode());
        }
        User actor = getActor(actorUsername);

        PurchaseOrder po = new PurchaseOrder();
        po.setPoNumber("PO-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        po.setSupplier(supplier);
        po.setWarehouse(warehouse);
        po.setStatus(PurchaseOrderStatus.DRAFT);
        po.setCreatedBy(actor);
        po.setCreatedAt(LocalDateTime.now());

        BigDecimal total = BigDecimal.ZERO;
        for (OrderItemRequest req : itemRequests) {
            if (req.quantity() == null || req.quantity() <= 0) {
                throw new BusinessRuleException("Sipariş kalemi miktarı sıfırdan büyük olmalıdır.");
            }
            Product product = productRepository.findById(req.productId())
                    .orElseThrow(() -> new BusinessRuleException("Ürün bulunamadı: " + req.productId()));
            if (!product.isActive()) {
                throw new BusinessRuleException("Pasif ürün siparişe eklenemez: " + product.getSku());
            }
            StorageZone zone = storageZoneRepository.findById(req.zoneId())
                    .orElseThrow(() -> new BusinessRuleException("Bölge bulunamadı: " + req.zoneId()));
            if (!zone.isActive() || !zone.getWarehouse().getId().equals(warehouse.getId())) {
                throw new BusinessRuleException("Geçersiz veya seçilen depoya ait olmayan raf/bölge.");
            }

            BigDecimal rawPrice = req.unitPrice() != null ? req.unitPrice() : product.getUnitCost();
            if (rawPrice == null || rawPrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessRuleException("Birim fiyat negatif olamaz.");
            }
            BigDecimal unitPrice = rawPrice.setScale(2, RoundingMode.HALF_UP);
            PurchaseOrderItem item = new PurchaseOrderItem();
            item.setPurchaseOrder(po);
            item.setProduct(product);
            item.setZone(zone);
            item.setOrderedQty(req.quantity());
            item.setReceivedQty(0);
            item.setUnitPrice(unitPrice);
            po.getItems().add(item);

            total = total.add(unitPrice.multiply(BigDecimal.valueOf(req.quantity()))).setScale(2, RoundingMode.HALF_UP);
        }

        po.setTotalAmount(total.setScale(2, RoundingMode.HALF_UP));
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        auditLogService.log(actor.getUsername(), "CREATE_PO", "PurchaseOrder", saved.getId(),
                "Satın alma siparişi oluşturuldu: " + saved.getPoNumber() + " (Tutar: " + saved.getTotalAmount() + ")");
        return saved;
    }

    @Transactional
    public PurchaseOrder approvePurchaseOrder(Long poId, String actorUsername) {
        PurchaseOrder po = findById(poId);
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new BusinessRuleException("Yalnızca DRAFT durumundaki satın alma siparişleri onaylanabilir.");
        }
        validateOrderEntitiesActive(po);
        User actor = getActor(actorUsername);
        po.setStatus(PurchaseOrderStatus.APPROVED);
        po.setApprovedBy(actor);
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        auditLogService.log(actor.getUsername(), "APPROVE_PO", "PurchaseOrder", saved.getId(),
                "Satın alma siparişi onaylandı: " + saved.getPoNumber());
        return saved;
    }

    @Transactional
    public PurchaseOrder receivePurchaseOrder(Long poId, String actorUsername) {
        PurchaseOrder po = findById(poId);
        if (po.getStatus() != PurchaseOrderStatus.APPROVED) {
            throw new BusinessRuleException("Yalnızca APPROVED durumundaki satın alma siparişleri için mal kabulü yapılabilir.");
        }
        validateOrderEntitiesActive(po);
        User actor = getActor(actorUsername);
        LocalDateTime now = LocalDateTime.now();

        java.util.Map<String, Long> totalReceivedByKey = new java.util.LinkedHashMap<>();
        java.util.Map<String, PurchaseOrderItem> sampleItemByKey = new java.util.LinkedHashMap<>();
        for (PurchaseOrderItem item : po.getItems()) {
            String key = item.getProduct().getId() + ":" + po.getWarehouse().getId() + ":" + item.getZone().getId();
            totalReceivedByKey.merge(key, (long) item.getOrderedQty(), Long::sum);
            sampleItemByKey.putIfAbsent(key, item);
        }
        for (var entry : totalReceivedByKey.entrySet()) {
            PurchaseOrderItem sample = sampleItemByKey.get(entry.getKey());
            long totalReceivedQty = entry.getValue();
            long currentQty = stockBalanceRepository
                    .findByProductIdAndWarehouseIdAndZoneId(
                            sample.getProduct().getId(),
                            po.getWarehouse().getId(),
                            sample.getZone().getId())
                    .map(b -> b.getQuantity() != null ? (long) b.getQuantity() : 0L)
                    .orElse(0L);
            if (currentQty + totalReceivedQty > Integer.MAX_VALUE) {
                throw new BusinessRuleException("Stok miktarı maksimum sınırı aşıyor.");
            }
        }

        for (PurchaseOrderItem item : po.getItems()) {
            item.setReceivedQty(item.getOrderedQty());

            StockBalance balance = stockBalanceRepository
                    .findByProductIdAndWarehouseIdAndZoneId(
                            item.getProduct().getId(),
                            po.getWarehouse().getId(),
                            item.getZone().getId())
                    .orElseGet(() -> {
                        StockBalance nb = new StockBalance();
                        nb.setProduct(item.getProduct());
                        nb.setWarehouse(po.getWarehouse());
                        nb.setZone(item.getZone());
                        nb.setQuantity(0);
                        nb.setReservedQuantity(0);
                        return nb;
                    });

            long updatedQty = (long) balance.getQuantity() + item.getOrderedQty();
            if (updatedQty > Integer.MAX_VALUE) {
                throw new BusinessRuleException("Stok miktarı maksimum sınırı aşıyor.");
            }
            balance.setQuantity((int) updatedQty);
            balance.setUpdatedAt(now);
            stockBalanceRepository.save(balance);

            StockMovement movement = new StockMovement();
            movement.setProduct(item.getProduct());
            movement.setWarehouse(po.getWarehouse());
            movement.setZone(item.getZone());
            movement.setMovementType(MovementType.IN);
            movement.setQuantity(item.getOrderedQty());
            movement.setReferenceType("PURCHASE_ORDER");
            movement.setReferenceId(po.getId());
            movement.setNote("Mal kabul: " + po.getPoNumber());
            movement.setCreatedBy(actor);
            movement.setCreatedAt(now);
            stockMovementRepository.save(movement);
        }

        po.setStatus(PurchaseOrderStatus.RECEIVED);
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        auditLogService.log(actor.getUsername(), "RECEIVE_PO", "PurchaseOrder", saved.getId(),
                "Mal kabul tamamlandı: " + saved.getPoNumber());
        return saved;
    }

    @Transactional
    public PurchaseOrder cancelPurchaseOrder(Long poId, String actorUsername) {
        PurchaseOrder po = findById(poId);
        if (po.getStatus() == PurchaseOrderStatus.RECEIVED) {
            throw new BusinessRuleException("Mal kabulü yapılmış (RECEIVED) satın alma siparişi iptal edilemez.");
        }
        if (po.getStatus() == PurchaseOrderStatus.CANCELLED) {
            throw new BusinessRuleException("Sipariş zaten iptal edilmiş.");
        }
        User actor = getActor(actorUsername);
        po.setStatus(PurchaseOrderStatus.CANCELLED);
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        auditLogService.log(actor.getUsername(), "CANCEL_PO", "PurchaseOrder", saved.getId(),
                "Satın alma siparişi iptal edildi: " + saved.getPoNumber());
        return saved;
    }

    private void validateOrderEntitiesActive(PurchaseOrder po) {
        if (po.getSupplier() != null && !po.getSupplier().isActive()) {
            throw new BusinessRuleException("Pasif tedarikçi ile işlem yapılamaz: " + po.getSupplier().getName());
        }
        if (po.getWarehouse() != null && !po.getWarehouse().isActive()) {
            throw new BusinessRuleException("Pasif depo ile işlem yapılamaz: " + po.getWarehouse().getCode());
        }
        for (PurchaseOrderItem item : po.getItems()) {
            if (!item.getProduct().isActive()) {
                throw new BusinessRuleException("Pasif ürün ile işlem yapılamaz: " + item.getProduct().getSku());
            }
            if (!item.getZone().isActive()) {
                throw new BusinessRuleException("Pasif raf/bölge ile işlem yapılamaz: " + item.getZone().getZoneCode());
            }
        }
    }

    private User getActor(String actorUsername) {
        return userRepository.findByUsername(actorUsername)
                .orElseThrow(() -> new BusinessRuleException("Kullanıcı bulunamadı: " + actorUsername));
    }
}
