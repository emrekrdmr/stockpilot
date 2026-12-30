package com.stockpilot.service;

import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.MovementType;
import com.stockpilot.entity.enums.SalesOrderStatus;
import com.stockpilot.entity.enums.ShipmentStatus;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ShipmentService {

    private final ShipmentRepository shipmentRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final StockBalanceRepository stockBalanceRepository;
    private final StockMovementRepository stockMovementRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<Shipment> findAll() {
        return shipmentRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Shipment findById(Long id) {
        return shipmentRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException("Sevkiyat bulunamadı: " + id));
    }

    @Transactional
    public Shipment shipOrder(Long shipmentId, String carrier, String trackingNo, String actorUsername) {
        if (!StringUtils.hasText(carrier) || !StringUtils.hasText(trackingNo)) {
            throw new BusinessRuleException("Kargo firması ve takip numarası boş bırakılamaz.");
        }
        Shipment shipment = findById(shipmentId);
        if (shipment.getStatus() != ShipmentStatus.PREPARING) {
            throw new BusinessRuleException("Yalnızca PREPARING durumundaki sevkiyatlar yola çıkarılabilir.");
        }
        User actor = getActor(actorUsername);
        SalesOrder so = shipment.getSalesOrder();
        validateOrderEntitiesActive(so);
        LocalDateTime now = LocalDateTime.now();

        for (SalesOrderItem item : so.getItems()) {
            StockBalance balance = stockBalanceRepository
                    .findByProductIdAndWarehouseIdAndZoneId(
                            item.getProduct().getId(),
                            so.getWarehouse().getId(),
                            item.getZone().getId())
                    .orElseThrow(() -> new BusinessRuleException(
                            "Sevkiyat için stok bakiyesi bulunamadı: " + item.getProduct().getSku()));

            if (balance.getQuantity() < item.getQuantity()) {
                throw new BusinessRuleException("Fiziksel stok yetersiz: " + item.getProduct().getSku());
            }
            if (balance.getReservedQuantity() < item.getQuantity()) {
                throw new BusinessRuleException("Rezerve stok miktarı sipariş miktarından düşük.");
            }

            balance.setQuantity(balance.getQuantity() - item.getQuantity());
            balance.setReservedQuantity(balance.getReservedQuantity() - item.getQuantity());
            balance.setUpdatedAt(now);
            stockBalanceRepository.save(balance);

            StockMovement movement = new StockMovement();
            movement.setProduct(item.getProduct());
            movement.setWarehouse(so.getWarehouse());
            movement.setZone(item.getZone());
            movement.setMovementType(MovementType.OUT);
            movement.setQuantity(item.getQuantity());
            movement.setReferenceType("SALES_ORDER");
            movement.setReferenceId(so.getId());
            movement.setNote("Sevkiyat çıkışı: " + shipment.getShipmentNo());
            movement.setCreatedBy(actor);
            movement.setCreatedAt(now);
            stockMovementRepository.save(movement);
        }

        shipment.setCarrier(carrier.trim());
        shipment.setTrackingNo(trackingNo.trim());
        shipment.setStatus(ShipmentStatus.IN_TRANSIT);
        shipment.setShippedAt(now);
        Shipment savedShipment = shipmentRepository.save(shipment);

        so.setStatus(SalesOrderStatus.SHIPPED);
        salesOrderRepository.save(so);

        auditLogService.log(actor.getUsername(), "SHIP_ORDER", "Shipment", savedShipment.getId(),
                "Sevkiyat yola çıktı: " + savedShipment.getShipmentNo() + " (Kargo: " + carrier + ")");
        return savedShipment;
    }

    @Transactional
    public Shipment deliverShipment(Long shipmentId, String actorUsername) {
        Shipment shipment = findById(shipmentId);
        if (shipment.getStatus() != ShipmentStatus.IN_TRANSIT) {
            throw new BusinessRuleException("Yalnızca IN_TRANSIT durumundaki sevkiyatlar teslim edildi olarak işaretlenebilir.");
        }
        User actor = getActor(actorUsername);

        shipment.setStatus(ShipmentStatus.DELIVERED);
        Shipment saved = shipmentRepository.save(shipment);

        SalesOrder so = shipment.getSalesOrder();
        so.setStatus(SalesOrderStatus.DELIVERED);
        salesOrderRepository.save(so);

        auditLogService.log(actor.getUsername(), "DELIVER_SHIPMENT", "Shipment", saved.getId(),
                "Sevkiyat teslim edildi: " + saved.getShipmentNo());
        return saved;
    }

    @Transactional
    public Shipment cancelShipment(Long shipmentId, String actorUsername) {
        return cancelShipment(shipmentId, false, actorUsername);
    }

    @Transactional
    public Shipment cancelShipment(Long shipmentId, boolean physicallyReturned, String actorUsername) {
        Shipment shipment = findById(shipmentId);
        if (shipment.getStatus() == ShipmentStatus.DELIVERED) {
            throw new BusinessRuleException("Teslim edilmiş (DELIVERED) sevkiyat iptal edilemez.");
        }
        if (shipment.getStatus() == ShipmentStatus.CANCELLED) {
            throw new BusinessRuleException("Sevkiyat zaten iptal edilmiş.");
        }
        if (shipment.getStatus() == ShipmentStatus.IN_TRANSIT && !physicallyReturned) {
            throw new BusinessRuleException("Yoldaki (IN_TRANSIT) sevkiyatın iptali için ürünlerin depoya fiziksel olarak geri döndüğü onaylanmalıdır.");
        }

        User actor = getActor(actorUsername);
        SalesOrder so = shipment.getSalesOrder();
        LocalDateTime now = LocalDateTime.now();

        if (shipment.getStatus() == ShipmentStatus.PREPARING) {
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
        } else if (shipment.getStatus() == ShipmentStatus.IN_TRANSIT) {
            validateReturnTargetsActive(so);
            for (SalesOrderItem item : so.getItems()) {
                StockBalance balance = stockBalanceRepository
                        .findByProductIdAndWarehouseIdAndZoneId(
                                item.getProduct().getId(),
                                so.getWarehouse().getId(),
                                item.getZone().getId())
                        .orElseGet(() -> {
                            StockBalance nb = new StockBalance();
                            nb.setProduct(item.getProduct());
                            nb.setWarehouse(so.getWarehouse());
                            nb.setZone(item.getZone());
                            nb.setQuantity(0);
                            nb.setReservedQuantity(0);
                            return nb;
                        });
                long updatedQty = (long) balance.getQuantity() + item.getQuantity();
                if (updatedQty > Integer.MAX_VALUE) {
                    throw new BusinessRuleException("Stok miktarı maksimum sınırı aşıyor.");
                }
                balance.setQuantity((int) updatedQty);
                balance.setUpdatedAt(now);
                stockBalanceRepository.save(balance);

                StockMovement returnMov = new StockMovement();
                returnMov.setProduct(item.getProduct());
                returnMov.setWarehouse(so.getWarehouse());
                returnMov.setZone(item.getZone());
                returnMov.setMovementType(MovementType.RETURN);
                returnMov.setQuantity(item.getQuantity());
                returnMov.setReferenceType("SHIPMENT");
                returnMov.setReferenceId(shipment.getId());
                returnMov.setNote("Sevkiyat iptali iadesi: " + shipment.getShipmentNo());
                returnMov.setCreatedBy(actor);
                returnMov.setCreatedAt(now);
                stockMovementRepository.save(returnMov);
            }
        }

        shipment.setStatus(ShipmentStatus.CANCELLED);
        Shipment saved = shipmentRepository.save(shipment);

        so.setStatus(SalesOrderStatus.CANCELLED);
        salesOrderRepository.save(so);

        auditLogService.log(actor.getUsername(), "CANCEL_SHIPMENT", "Shipment", saved.getId(),
                "Sevkiyat ve bağlı satış siparişi iptal edildi: " + saved.getShipmentNo());
        return saved;
    }

    private void validateOrderEntitiesActive(SalesOrder so) {
        if (so.getCustomer() != null && !so.getCustomer().isActive()) {
            throw new BusinessRuleException("Pasif müşteri sevkiyatı yapılamaz: " + so.getCustomer().getName());
        }
        if (so.getWarehouse() != null && !so.getWarehouse().isActive()) {
            throw new BusinessRuleException("Pasif depo üzerinden sevkiyat yapılamaz: " + so.getWarehouse().getCode());
        }
        for (SalesOrderItem item : so.getItems()) {
            if (!item.getProduct().isActive()) {
                throw new BusinessRuleException("Pasif ürün sevk edilemez: " + item.getProduct().getSku());
            }
            if (!item.getZone().isActive()) {
                throw new BusinessRuleException("Pasif raf/bölgeden sevkiyat yapılamaz: " + item.getZone().getZoneCode());
            }
        }
    }

    private void validateReturnTargetsActive(SalesOrder so) {
        if (so.getWarehouse() != null && !so.getWarehouse().isActive()) {
            throw new BusinessRuleException("Pasif depoya sevkiyat iadesi yapılamaz: " + so.getWarehouse().getCode());
        }
        for (SalesOrderItem item : so.getItems()) {
            if (item.getProduct() != null && !item.getProduct().isActive()) {
                throw new BusinessRuleException("Pasif ürüne sevkiyat iadesi yapılamaz: " + item.getProduct().getSku());
            }
            if (item.getZone() != null && !item.getZone().isActive()) {
                throw new BusinessRuleException("Pasif raf/bölgeye sevkiyat iadesi yapılamaz: " + item.getZone().getZoneCode());
            }
        }
    }

    private User getActor(String actorUsername) {
        return userRepository.findByUsername(actorUsername)
                .orElseThrow(() -> new BusinessRuleException("Kullanıcı bulunamadı: " + actorUsername));
    }
}
