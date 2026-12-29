package com.stockpilot.unit;

import com.stockpilot.dto.OrderItemRequest;
import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.SalesOrderStatus;
import com.stockpilot.entity.enums.ShipmentStatus;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import com.stockpilot.service.AuditLogService;
import com.stockpilot.service.SalesOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SalesOrderServiceUnitTest {

    @Mock private SalesOrderRepository salesOrderRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private WarehouseRepository warehouseRepository;
    @Mock private ProductRepository productRepository;
    @Mock private StorageZoneRepository storageZoneRepository;
    @Mock private StockBalanceRepository stockBalanceRepository;
    @Mock private ShipmentRepository shipmentRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditLogService auditLogService;

    @InjectMocks
    private SalesOrderService salesOrderService;

    private Customer customer;
    private Warehouse warehouse;
    private StorageZone zone;
    private Product product1;
    private Product product2;
    private User actor;

    @BeforeEach
    void setUp() {
        customer = new Customer();
        customer.setId(1L);
        customer.setName("Müşteri A");
        customer.setActive(true);

        warehouse = new Warehouse();
        warehouse.setId(1L);
        warehouse.setCode("WH-1");
        warehouse.setActive(true);

        zone = new StorageZone();
        zone.setId(10L);
        zone.setWarehouse(warehouse);
        zone.setZoneCode("Z-1");
        zone.setActive(true);

        product1 = new Product();
        product1.setId(101L);
        product1.setSku("SKU-1");
        product1.setSalePrice(new BigDecimal("100.00"));
        product1.setActive(true);

        product2 = new Product();
        product2.setId(102L);
        product2.setSku("SKU-2");
        product2.setSalePrice(new BigDecimal("50.00"));
        product2.setActive(true);

        actor = new User();
        actor.setId(1L);
        actor.setUsername("manager");
    }

    @Test
    void createSalesOrder_createsDraftOrderWithCalculatedTotal() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(warehouse));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(productRepository.findById(101L)).thenReturn(Optional.of(product1));
        when(storageZoneRepository.findById(10L)).thenReturn(Optional.of(zone));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenAnswer(i -> i.getArgument(0));

        SalesOrder so = salesOrderService.createSalesOrder(
                1L, 1L, List.of(new OrderItemRequest(101L, 10L, 3, null)), "manager");

        assertThat(so.getStatus()).isEqualTo(SalesOrderStatus.DRAFT);
        assertThat(so.getTotalAmount()).isEqualByComparingTo("300.00");
        assertThat(so.getItems()).hasSize(1);
    }

    @Test
    void createSalesOrder_throwsWhenCustomerIsInactive() {
        customer.setActive(false);
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));

        assertThatThrownBy(() -> salesOrderService.createSalesOrder(
                1L, 1L, List.of(new OrderItemRequest(101L, 10L, 1, null)), "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pasif müşteri");
    }

    @Test
    void approveSalesOrder_reservesStockAndCreatesPreparingShipment() {
        SalesOrder so = new SalesOrder();
        so.setId(1L);
        so.setSoNumber("SO-001");
        so.setWarehouse(warehouse);
        so.setStatus(SalesOrderStatus.DRAFT);

        SalesOrderItem item = new SalesOrderItem();
        item.setProduct(product1);
        item.setZone(zone);
        item.setQuantity(5);
        so.getItems().add(item);

        StockBalance balance = new StockBalance();
        balance.setQuantity(20);
        balance.setReservedQuantity(2);

        when(salesOrderRepository.findById(1L)).thenReturn(Optional.of(so));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(101L, 1L, 10L)).thenReturn(Optional.of(balance));
        when(salesOrderRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        SalesOrder result = salesOrderService.approveSalesOrder(1L, "manager");

        assertThat(result.getStatus()).isEqualTo(SalesOrderStatus.APPROVED);
        assertThat(balance.getReservedQuantity()).isEqualTo(7);

        ArgumentCaptor<Shipment> shipmentCaptor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepository).save(shipmentCaptor.capture());
        assertThat(shipmentCaptor.getValue().getStatus()).isEqualTo(ShipmentStatus.PREPARING);
    }

    @Test
    void approveSalesOrder_multiItem_doesNotReserveAnyItemIfSecondItemLacksStock() {
        SalesOrder so = new SalesOrder();
        so.setId(1L);
        so.setSoNumber("SO-MULTI");
        so.setWarehouse(warehouse);
        so.setStatus(SalesOrderStatus.DRAFT);

        SalesOrderItem item1 = new SalesOrderItem();
        item1.setProduct(product1);
        item1.setZone(zone);
        item1.setQuantity(5);

        SalesOrderItem item2 = new SalesOrderItem();
        item2.setProduct(product2);
        item2.setZone(zone);
        item2.setQuantity(10);

        so.getItems().addAll(List.of(item1, item2));

        StockBalance bal1 = new StockBalance();
        bal1.setQuantity(50);
        bal1.setReservedQuantity(0);

        StockBalance bal2 = new StockBalance();
        bal2.setQuantity(8);
        bal2.setReservedQuantity(0); // insufficient for 10

        when(salesOrderRepository.findById(1L)).thenReturn(Optional.of(so));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(101L, 1L, 10L)).thenReturn(Optional.of(bal1));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(102L, 1L, 10L)).thenReturn(Optional.of(bal2));

        assertThatThrownBy(() -> salesOrderService.approveSalesOrder(1L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Yetersiz kullanılabilir stok");

        assertThat(bal1.getReservedQuantity()).isEqualTo(0);
        verify(stockBalanceRepository, never()).save(any());
        verify(shipmentRepository, never()).save(any());
    }

    @Test
    void approveSalesOrder_duplicateProductLinesExceedingAvailableStockThrows() {
        SalesOrder so = new SalesOrder();
        so.setId(2L);
        so.setSoNumber("SO-DUP");
        so.setWarehouse(warehouse);
        so.setStatus(SalesOrderStatus.DRAFT);

        SalesOrderItem item1 = new SalesOrderItem();
        item1.setProduct(product1);
        item1.setZone(zone);
        item1.setQuantity(6);

        SalesOrderItem item2 = new SalesOrderItem();
        item2.setProduct(product1);
        item2.setZone(zone);
        item2.setQuantity(6);

        so.getItems().addAll(List.of(item1, item2));

        StockBalance bal = new StockBalance();
        bal.setQuantity(10);
        bal.setReservedQuantity(0); // available = 10 < 6 + 6 = 12

        when(salesOrderRepository.findById(2L)).thenReturn(Optional.of(so));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(101L, 1L, 10L)).thenReturn(Optional.of(bal));

        assertThatThrownBy(() -> salesOrderService.approveSalesOrder(2L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Yetersiz kullanılabilir stok");

        assertThat(bal.getReservedQuantity()).isEqualTo(0);
        verify(stockBalanceRepository, never()).save(any());
    }

    @Test
    void approveSalesOrder_throwsWhenNotDraft() {
        SalesOrder so = new SalesOrder();
        so.setId(1L);
        so.setStatus(SalesOrderStatus.APPROVED);
        when(salesOrderRepository.findById(1L)).thenReturn(Optional.of(so));

        assertThatThrownBy(() -> salesOrderService.approveSalesOrder(1L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("DRAFT");
    }

    @Test
    void cancelSalesOrder_approved_releasesReservedAndCancelsShipment() {
        SalesOrder so = new SalesOrder();
        so.setId(1L);
        so.setSoNumber("SO-APP");
        so.setWarehouse(warehouse);
        so.setStatus(SalesOrderStatus.APPROVED);

        SalesOrderItem item = new SalesOrderItem();
        item.setProduct(product1);
        item.setZone(zone);
        item.setQuantity(6);
        so.getItems().add(item);

        StockBalance balance = new StockBalance();
        balance.setQuantity(20);
        balance.setReservedQuantity(6);

        Shipment shipment = new Shipment();
        shipment.setStatus(ShipmentStatus.PREPARING);

        when(salesOrderRepository.findById(1L)).thenReturn(Optional.of(so));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(101L, 1L, 10L)).thenReturn(Optional.of(balance));
        when(shipmentRepository.findBySalesOrderId(1L)).thenReturn(Optional.of(shipment));
        when(salesOrderRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        SalesOrder result = salesOrderService.cancelSalesOrder(1L, "manager");

        assertThat(result.getStatus()).isEqualTo(SalesOrderStatus.CANCELLED);
        assertThat(balance.getReservedQuantity()).isEqualTo(0);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.CANCELLED);
    }

    @Test
    void cancelSalesOrder_draft_cancelsDirectly() {
        SalesOrder so = new SalesOrder();
        so.setId(1L);
        so.setSoNumber("SO-DRF");
        so.setStatus(SalesOrderStatus.DRAFT);

        when(salesOrderRepository.findById(1L)).thenReturn(Optional.of(so));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(salesOrderRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        SalesOrder result = salesOrderService.cancelSalesOrder(1L, "manager");

        assertThat(result.getStatus()).isEqualTo(SalesOrderStatus.CANCELLED);
        verify(stockBalanceRepository, never()).save(any());
    }

    @Test
    void cancelSalesOrder_throwsWhenShippedOrDelivered() {
        SalesOrder shipped = new SalesOrder();
        shipped.setId(1L);
        shipped.setStatus(SalesOrderStatus.SHIPPED);

        SalesOrder delivered = new SalesOrder();
        delivered.setId(2L);
        delivered.setStatus(SalesOrderStatus.DELIVERED);

        when(salesOrderRepository.findById(1L)).thenReturn(Optional.of(shipped));
        when(salesOrderRepository.findById(2L)).thenReturn(Optional.of(delivered));

        assertThatThrownBy(() -> salesOrderService.cancelSalesOrder(1L, "manager"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> salesOrderService.cancelSalesOrder(2L, "manager"))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void SalesOrderNegativePriceTest() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(warehouse));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(productRepository.findById(101L)).thenReturn(Optional.of(product1));
        when(storageZoneRepository.findById(10L)).thenReturn(Optional.of(zone));

        assertThatThrownBy(() -> salesOrderService.createSalesOrder(
                1L, 1L, List.of(new OrderItemRequest(101L, 10L, 2, new BigDecimal("-15.00"))), "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("negatif");

        verify(salesOrderRepository, never()).save(any());
    }

    @Test
    void approveSalesOrder_throwsWhenAggregatedQuantityOverflowsIntegerMax() {
        SalesOrder so = new SalesOrder();
        so.setId(99L);
        so.setSoNumber("SO-OVF");
        so.setWarehouse(warehouse);
        so.setStatus(SalesOrderStatus.DRAFT);

        SalesOrderItem item1 = new SalesOrderItem();
        item1.setProduct(product1);
        item1.setZone(zone);
        item1.setQuantity(Integer.MAX_VALUE);

        SalesOrderItem item2 = new SalesOrderItem();
        item2.setProduct(product1);
        item2.setZone(zone);
        item2.setQuantity(5);

        so.getItems().addAll(List.of(item1, item2));

        when(salesOrderRepository.findById(99L)).thenReturn(Optional.of(so));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));

        assertThatThrownBy(() -> salesOrderService.approveSalesOrder(99L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("maksimum sınırı aşıyor");

        verify(stockBalanceRepository, never()).save(any());
    }

    @Test
    void cancelSalesOrder_approved_throwsWhenReservedQuantityIsInsufficient() {
        SalesOrder so = new SalesOrder();
        so.setId(88L);
        so.setSoNumber("SO-RES-LOW");
        so.setWarehouse(warehouse);
        so.setStatus(SalesOrderStatus.APPROVED);

        SalesOrderItem item = new SalesOrderItem();
        item.setProduct(product1);
        item.setZone(zone);
        item.setQuantity(10);
        so.getItems().add(item);

        StockBalance balance = new StockBalance();
        balance.setQuantity(20);
        balance.setReservedQuantity(4);

        when(salesOrderRepository.findById(88L)).thenReturn(Optional.of(so));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(101L, 1L, 10L)).thenReturn(Optional.of(balance));

        assertThatThrownBy(() -> salesOrderService.cancelSalesOrder(88L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Rezerve stok miktarı");

        verify(stockBalanceRepository, never()).save(any());
    }
}
