package com.stockpilot.unit;

import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.MovementType;
import com.stockpilot.entity.enums.SalesOrderStatus;
import com.stockpilot.entity.enums.ShipmentStatus;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import com.stockpilot.service.AuditLogService;
import com.stockpilot.service.ShipmentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShipmentServiceUnitTest {

    @Mock private ShipmentRepository shipmentRepository;
    @Mock private SalesOrderRepository salesOrderRepository;
    @Mock private StockBalanceRepository stockBalanceRepository;
    @Mock private StockMovementRepository stockMovementRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditLogService auditLogService;

    @InjectMocks
    private ShipmentService shipmentService;

    private Warehouse warehouse;
    private StorageZone zone;
    private Product product;
    private SalesOrder salesOrder;
    private Shipment shipment;
    private User actor;

    @BeforeEach
    void setUp() {
        warehouse = new Warehouse();
        warehouse.setId(1L);
        warehouse.setCode("WH-1");

        zone = new StorageZone();
        zone.setId(10L);
        zone.setWarehouse(warehouse);
        zone.setZoneCode("Z-1");

        product = new Product();
        product.setId(100L);
        product.setSku("SKU-1");

        salesOrder = new SalesOrder();
        salesOrder.setId(5L);
        salesOrder.setSoNumber("SO-5");
        salesOrder.setWarehouse(warehouse);
        salesOrder.setStatus(SalesOrderStatus.APPROVED);

        SalesOrderItem item = new SalesOrderItem();
        item.setProduct(product);
        item.setZone(zone);
        item.setQuantity(8);
        salesOrder.getItems().add(item);

        shipment = new Shipment();
        shipment.setId(7L);
        shipment.setShipmentNo("SHP-7");
        shipment.setSalesOrder(salesOrder);
        shipment.setStatus(ShipmentStatus.PREPARING);

        actor = new User();
        actor.setId(1L);
        actor.setUsername("staff");
    }

    @Test
    void shipOrder_transitionsToInTransitDeductsPhysicalAndReservedAndCreatesOutMovement() {
        StockBalance balance = new StockBalance();
        balance.setQuantity(20);
        balance.setReservedQuantity(8);

        when(shipmentRepository.findById(7L)).thenReturn(Optional.of(shipment));
        when(userRepository.findByUsername("staff")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(100L, 1L, 10L)).thenReturn(Optional.of(balance));
        when(shipmentRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        Shipment result = shipmentService.shipOrder(7L, "Yurtiçi", "YK-123", "staff");

        assertThat(result.getStatus()).isEqualTo(ShipmentStatus.IN_TRANSIT);
        assertThat(result.getCarrier()).isEqualTo("Yurtiçi");
        assertThat(result.getTrackingNo()).isEqualTo("YK-123");
        assertThat(result.getShippedAt()).isNotNull();
        assertThat(salesOrder.getStatus()).isEqualTo(SalesOrderStatus.SHIPPED);
        assertThat(balance.getQuantity()).isEqualTo(12);
        assertThat(balance.getReservedQuantity()).isEqualTo(0);

        ArgumentCaptor<StockMovement> movCaptor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(movCaptor.capture());
        assertThat(movCaptor.getValue().getMovementType()).isEqualTo(MovementType.OUT);
        assertThat(movCaptor.getValue().getQuantity()).isEqualTo(8);
    }

    @Test
    void deliverShipment_transitionsInTransitToDelivered() {
        shipment.setStatus(ShipmentStatus.IN_TRANSIT);
        salesOrder.setStatus(SalesOrderStatus.SHIPPED);

        when(shipmentRepository.findById(7L)).thenReturn(Optional.of(shipment));
        when(userRepository.findByUsername("staff")).thenReturn(Optional.of(actor));
        when(shipmentRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        Shipment result = shipmentService.deliverShipment(7L, "staff");

        assertThat(result.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(salesOrder.getStatus()).isEqualTo(SalesOrderStatus.DELIVERED);
    }

    @Test
    void deliverShipment_throwsWhenNotInTransit() {
        shipment.setStatus(ShipmentStatus.PREPARING);
        when(shipmentRepository.findById(7L)).thenReturn(Optional.of(shipment));

        assertThatThrownBy(() -> shipmentService.deliverShipment(7L, "staff"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("IN_TRANSIT");
    }

    @Test
    void cancelShipment_preparing_releasesReservedWithoutReturnMovement() {
        StockBalance balance = new StockBalance();
        balance.setQuantity(20);
        balance.setReservedQuantity(8);

        when(shipmentRepository.findById(7L)).thenReturn(Optional.of(shipment));
        when(userRepository.findByUsername("staff")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(100L, 1L, 10L)).thenReturn(Optional.of(balance));
        when(shipmentRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        Shipment result = shipmentService.cancelShipment(7L, true, "staff");

        assertThat(result.getStatus()).isEqualTo(ShipmentStatus.CANCELLED);
        assertThat(salesOrder.getStatus()).isEqualTo(SalesOrderStatus.CANCELLED);
        assertThat(balance.getQuantity()).isEqualTo(20);
        assertThat(balance.getReservedQuantity()).isEqualTo(0);
        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    void cancelShipment_inTransit_restoresPhysicalStockAndCreatesReturnMovement() {
        shipment.setStatus(ShipmentStatus.IN_TRANSIT);
        salesOrder.setStatus(SalesOrderStatus.SHIPPED);

        StockBalance balance = new StockBalance();
        balance.setQuantity(12);
        balance.setReservedQuantity(0);

        when(shipmentRepository.findById(7L)).thenReturn(Optional.of(shipment));
        when(userRepository.findByUsername("staff")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(100L, 1L, 10L)).thenReturn(Optional.of(balance));
        when(shipmentRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        Shipment result = shipmentService.cancelShipment(7L, true, "staff");

        assertThat(result.getStatus()).isEqualTo(ShipmentStatus.CANCELLED);
        assertThat(salesOrder.getStatus()).isEqualTo(SalesOrderStatus.CANCELLED);
        assertThat(balance.getQuantity()).isEqualTo(20);

        ArgumentCaptor<StockMovement> movCaptor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(movCaptor.capture());
        assertThat(movCaptor.getValue().getMovementType()).isEqualTo(MovementType.RETURN);
        assertThat(movCaptor.getValue().getQuantity()).isEqualTo(8);
    }

    @Test
    void cancelShipment_throwsWhenAlreadyDelivered() {
        shipment.setStatus(ShipmentStatus.DELIVERED);
        when(shipmentRepository.findById(7L)).thenReturn(Optional.of(shipment));

        assertThatThrownBy(() -> shipmentService.cancelShipment(7L, "staff"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("DELIVERED");
    }

    @Test
    void shipOrder_throwsWhenReservedQuantityIsLessThanOrderQuantity() {
        StockBalance balance = new StockBalance();
        balance.setQuantity(20);
        balance.setReservedQuantity(3); // item quantity is 8

        when(shipmentRepository.findById(7L)).thenReturn(Optional.of(shipment));
        when(userRepository.findByUsername("staff")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(100L, 1L, 10L)).thenReturn(Optional.of(balance));

        assertThatThrownBy(() -> shipmentService.shipOrder(7L, "Yurtiçi", "YK-ERR", "staff"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Rezerve stok miktarı");

        verify(stockBalanceRepository, never()).save(any());
    }

    @Test
    void cancelShipment_inTransit_throwsWhenReturnOverflowsIntegerMax() {
        shipment.setStatus(ShipmentStatus.IN_TRANSIT);
        salesOrder.setStatus(SalesOrderStatus.SHIPPED);

        StockBalance balance = new StockBalance();
        balance.setQuantity(Integer.MAX_VALUE - 2);
        balance.setReservedQuantity(0);

        when(shipmentRepository.findById(7L)).thenReturn(Optional.of(shipment));
        when(userRepository.findByUsername("staff")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(100L, 1L, 10L)).thenReturn(Optional.of(balance));

        assertThatThrownBy(() -> shipmentService.cancelShipment(7L, true, "staff"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("maksimum sınırı aşıyor");

        verify(stockBalanceRepository, never()).save(any());
    }

    @Test
    void cancelShipment_inTransit_throwsWhenPhysicallyReturnedIsFalse() {
        shipment.setStatus(ShipmentStatus.IN_TRANSIT);
        salesOrder.setStatus(SalesOrderStatus.SHIPPED);

        when(shipmentRepository.findById(7L)).thenReturn(Optional.of(shipment));

        assertThatThrownBy(() -> shipmentService.cancelShipment(7L, false, "staff"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("fiziksel olarak geri döndüğü onaylanmalıdır");

        verify(stockBalanceRepository, never()).save(any());
    }

    @Test
    void shipOrder_throwsWhenCarrierOrTrackingNoIsBlank() {
        assertThatThrownBy(() -> shipmentService.shipOrder(7L, "   ", "YK-123", "staff"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("boş bırakılamaz");

        assertThatThrownBy(() -> shipmentService.shipOrder(7L, "Yurtiçi", "  ", "staff"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("boş bırakılamaz");
    }
}
