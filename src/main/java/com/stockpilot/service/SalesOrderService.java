package com.stockpilot.service;

import com.stockpilot.dto.OrderItemRequest;
import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.SalesOrderStatus;
import com.stockpilot.entity.enums.ShipmentStatus;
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
public class SalesOrderService {

    private final SalesOrderRepository salesOrderRepository;
    private final CustomerRepository customerRepository;
    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final StorageZoneRepository storageZoneRepository;
    private final StockBalanceRepository stockBalanceRepository;
    private final ShipmentRepository shipmentRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<SalesOrder> findAll() {
        return salesOrderRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public SalesOrder findById(Long id) {
        return salesOrderRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException("Satış siparişi bulunamadı: " + id));
    }

    @Transactional
    public SalesOrder createSalesOrder(Long customerId, Long warehouseId, List<OrderItemRequest> itemRequests,
                                       String actorUsername) {
        if (itemRequests == null || itemRequests.isEmpty()) {
            throw new BusinessRuleException("Satış siparişi en az bir kalem içermelidir.");
        }
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new BusinessRuleException("Müşteri bulunamadı: " + customerId));
        if (!customer.isActive()) {
            throw new BusinessRuleException("Pasif müşteri için satış siparişi oluşturulamaz: " + customer.getName());
        }
        Warehouse warehouse = warehouseRepository.findById(warehouseId)
                .orElseThrow(() -> new BusinessRuleException("Depo bulunamadı: " + warehouseId));
        if (!warehouse.isActive()) {
            throw new BusinessRuleException("Pasif depo için satış siparişi oluşturulamaz: " + warehouse.getCode());
        }
        User actor = getActor(actorUsername);

        SalesOrder so = new SalesOrder();
        so.setSoNumber("SO-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        so.setCustomer(customer);
        so.setWarehouse(warehouse);
        so.setStatus(SalesOrderStatus.DRAFT);
        so.setCreatedBy(actor);
        so.setCreatedAt(LocalDateTime.now());

        BigDecimal total = BigDecimal.ZERO;
        for (OrderItemRequest req : itemRequests) {
            if (req.quantity() == null || req.quantity() <= 0) {
                throw new BusinessRuleException("Sipariş kalemi miktarı sıfırdan büyük olmalıdır.");
            }
            Product product = productRepository.findById(req.productId())
                    .orElseThrow(() -> new BusinessRuleException("Ürün bulunamadı: " + req.productId()));
            if (!product.isActive()) {
                throw new BusinessRuleException("Pasif ürün satış siparişine eklenemez: " + product.getSku());
            }
            StorageZone zone = storageZoneRepository.findById(req.zoneId())
                    .orElseThrow(() -> new BusinessRuleException("Bölge bulunamadı: " + req.zoneId()));
            if (!zone.isActive() || !zone.getWarehouse().getId().equals(warehouse.getId())) {
                throw new BusinessRuleException("Geçersiz veya seçilen depoya ait olmayan raf/bölge.");
            }

            BigDecimal rawPrice = req.unitPrice() != null ? req.unitPrice() : product.getSalePrice();
            if (rawPrice == null || rawPrice.signum() < 0) {
                throw new BusinessRuleException("Satış siparişi birim fiyatı negatif veya boş olamaz.");
            }
            BigDecimal unitPrice = rawPrice.setScale(2, RoundingMode.HALF_UP);
            SalesOrderItem item = new SalesOrderItem();
            item.setSalesOrder(so);
            item.setProduct(product);
            item.setZone(zone);
            item.setQuantity(req.quantity());
            item.setUnitPrice(unitPrice);
            so.getItems().add(item);

            total = total.add(unitPrice.multiply(BigDecimal.valueOf(req.quantity()))).setScale(2, RoundingMode.HALF_UP);
        }

        so.setTotalAmount(total.setScale(2, RoundingMode.HALF_UP));
        SalesOrder saved = salesOrderRepository.save(so);
        auditLogService.log(actor.getUsername(), "CREATE_SO", "SalesOrder", saved.getId(),
                "Satış siparişi oluşturuldu: " + saved.getSoNumber() + " (Tutar: " + saved.getTotalAmount() + ")");
        return saved;
    }

    @Transactional
    public SalesOrder approveSalesOrder(Long soId, String actorUsername) {
        SalesOrder so = findById(soId);
        if (so.getStatus() != SalesOrderStatus.DRAFT) {
            throw new BusinessRuleException("Yalnızca DRAFT durumundaki satış siparişleri onaylanabilir.");
        }
        validateOrderEntitiesActive(so);
        User actor = getActor(actorUsername);
        LocalDateTime now = LocalDateTime.now();

        // Aggregate requested quantities per (product, warehouse, zone) before mutating any reservation
        java.util.Map<String, Long> requestedByKey = new java.util.LinkedHashMap<>();
        java.util.Map<String, SalesOrderItem> sampleItemByKey = new java.util.LinkedHashMap<>();
        for (SalesOrderItem item : so.getItems()) {
            String key = item.getProduct().getId() + ":" + so.getWarehouse().getId() + ":" + item.getZone().getId();
            requestedByKey.merge(key, (long) item.getQuantity(), Long::sum);
            sampleItemByKey.putIfAbsent(key, item);
        }

        for (var entry : requestedByKey.entrySet()) {
            SalesOrderItem sample = sampleItemByKey.get(entry.getKey());
            long totalRequested = entry.getValue();
            if (totalRequested > Integer.MAX_VALUE) {
                throw new BusinessRuleException("Toplam sipariş miktarı maksimum sınırı aşıyor.");
            }
            StockBalance balance = stockBalanceRepository
                    .findByProductIdAndWarehouseIdAndZoneId(
                            sample.getProduct().getId(),
                            so.getWarehouse().getId(),
                            sample.getZone().getId())
                    .orElseThrow(() -> new BusinessRuleException(
                            "Stok bakiyesi bulunamadı: " + sample.getProduct().getSku()
                                    + " (" + so.getWarehouse().getCode() + "/" + sample.getZone().getZoneCode() + ")"));

            if (balance.getAvailableQuantity() < totalRequested) {
                throw new BusinessRuleException(
                        "Yetersiz kullanılabilir stok (" + sample.getProduct().getSku() + "). "
                                + "Kullanılabilir: " + balance.getAvailableQuantity() + ", istenen: " + totalRequested);
            }
        }

        // Reserve stock for all items
        for (SalesOrderItem item : so.getItems()) {
            StockBalance balance = stockBalanceRepository
                    .findByProductIdAndWarehouseIdAndZoneId(
                            item.getProduct().getId(),
                            so.getWarehouse().getId(),
                            item.getZone().getId())
                    .orElseThrow();
            balance.setReservedQuantity(balance.getReservedQuantity() + item.getQuantity());
            balance.setUpdatedAt(now);
            stockBalanceRepository.save(balance);
        }

        so.setStatus(SalesOrderStatus.APPROVED);
        so.setApprovedBy(actor);
        SalesOrder saved = salesOrderRepository.save(so);

        Shipment shipment = new Shipment();
        shipment.setShipmentNo("SHP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        shipment.setSalesOrder(saved);
        shipment.setStatus(ShipmentStatus.PREPARING);
        shipmentRepository.save(shipment);

        auditLogService.log(actor.getUsername(), "APPROVE_SO", "SalesOrder", saved.getId(),
                "Satış siparişi onaylandı, stok rezerve edildi ve sevkiyat oluşturuldu: "
                        + saved.getSoNumber() + " -> " + shipment.getShipmentNo());
        return saved;
    }

    @Transactional
    public SalesOrder cancelSalesOrder(Long soId, String actorUsername) {
        SalesOrder so = findById(soId);
        if (so.getStatus() == SalesOrderStatus.SHIPPED || so.getStatus() == SalesOrderStatus.DELIVERED) {
            throw new BusinessRuleException("Sevk edilmiş veya teslim edilmiş satış siparişi doğrudan iptal edilemez.");
        }
        if (so.getStatus() == SalesOrderStatus.CANCELLED) {
            throw new BusinessRuleException("Satış siparişi zaten iptal edilmiş.");
        }
        User actor = getActor(actorUsername);
        LocalDateTime now = LocalDateTime.now();

        if (so.getStatus() == SalesOrderStatus.APPROVED) {
            for (SalesOrderItem item : so.getItems()) {
                StockBalance balance = stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(
                        item.getProduct().getId(),
                        so.getWarehouse().getId(),
                        item.getZone().getId()
                ).orElseThrow(() -> new BusinessRuleException(
                        "Rezerve stok bakiyesi bulunamadı: " + item.getProduct().getSku()));
                if (balance.getReservedQuantity() < item.getQuantity()) {
                    throw new BusinessRuleException("Rezerve stok miktarı sipariş miktarından düşük.");
                }
                balance.setReservedQuantity(balance.getReservedQuantity() - item.getQuantity());
                balance.setUpdatedAt(now);
                stockBalanceRepository.save(balance);
            }

            shipmentRepository.findBySalesOrderId(so.getId()).ifPresent(shipment -> {
                shipment.setStatus(ShipmentStatus.CANCELLED);
                shipmentRepository.save(shipment);
            });
        }

        so.setStatus(SalesOrderStatus.CANCELLED);
        SalesOrder saved = salesOrderRepository.save(so);
        auditLogService.log(actor.getUsername(), "CANCEL_SO", "SalesOrder", saved.getId(),
                "Satış siparişi iptal edildi: " + saved.getSoNumber());
        return saved;
    }

    private void validateOrderEntitiesActive(SalesOrder so) {
        if (so.getCustomer() != null && !so.getCustomer().isActive()) {
            throw new BusinessRuleException("Pasif müşteri ile işlem yapılamaz: " + so.getCustomer().getName());
        }
        if (so.getWarehouse() != null && !so.getWarehouse().isActive()) {
            throw new BusinessRuleException("Pasif depo ile işlem yapılamaz: " + so.getWarehouse().getCode());
        }
        for (SalesOrderItem item : so.getItems()) {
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
