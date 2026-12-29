package com.stockpilot.unit;

import com.stockpilot.dto.OrderItemRequest;
import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.PurchaseOrderStatus;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import com.stockpilot.service.AuditLogService;
import com.stockpilot.service.PurchaseOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class PurchaseOrderServiceUnitTest {

    @Mock private PurchaseOrderRepository purchaseOrderRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private WarehouseRepository warehouseRepository;
    @Mock private ProductRepository productRepository;
    @Mock private StorageZoneRepository storageZoneRepository;
    @Mock private StockBalanceRepository stockBalanceRepository;
    @Mock private StockMovementRepository stockMovementRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditLogService auditLogService;

    @InjectMocks
    private PurchaseOrderService purchaseOrderService;

    private Supplier supplier;
    private Warehouse warehouse;
    private StorageZone zone;
    private Product product;
    private User actor;

    @BeforeEach
    void setUp() {
        supplier = new Supplier();
        supplier.setId(1L);
        supplier.setName("Tedarikçi A");
        supplier.setActive(true);

        warehouse = new Warehouse();
        warehouse.setId(1L);
        warehouse.setCode("WH-1");
        warehouse.setActive(true);

        zone = new StorageZone();
        zone.setId(10L);
        zone.setWarehouse(warehouse);
        zone.setZoneCode("Z-1");
        zone.setActive(true);

        product = new Product();
        product.setId(100L);
        product.setSku("SKU-1");
        product.setUnitCost(new BigDecimal("50.00"));
        product.setActive(true);

        actor = new User();
        actor.setId(1L);
        actor.setUsername("manager");
    }

    @Test
    void createPurchaseOrder_createsDraftOrderAndCalculatesTotalAmount() {
        when(supplierRepository.findById(1L)).thenReturn(Optional.of(supplier));
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(warehouse));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(productRepository.findById(100L)).thenReturn(Optional.of(product));
        when(storageZoneRepository.findById(10L)).thenReturn(Optional.of(zone));
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(i -> i.getArgument(0));

        PurchaseOrder po = purchaseOrderService.createPurchaseOrder(
                1L, 1L, List.of(new OrderItemRequest(100L, 10L, 4, new BigDecimal("60.00"))), "manager");

        assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.DRAFT);
        assertThat(po.getTotalAmount()).isEqualByComparingTo("240.00");
        assertThat(po.getItems()).hasSize(1);
        verify(auditLogService).log(eq("manager"), eq("CREATE_PO"), eq("PurchaseOrder"), any(), anyString());
    }

    @Test
    void createPurchaseOrder_throwsWhenItemsEmpty() {
        assertThatThrownBy(() -> purchaseOrderService.createPurchaseOrder(1L, 1L, List.of(), "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("en az bir kalem");
    }

    @Test
    void createPurchaseOrder_throwsWhenUnitPriceIsNegative() {
        when(supplierRepository.findById(1L)).thenReturn(Optional.of(supplier));
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(warehouse));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(productRepository.findById(100L)).thenReturn(Optional.of(product));
        when(storageZoneRepository.findById(10L)).thenReturn(Optional.of(zone));

        assertThatThrownBy(() -> purchaseOrderService.createPurchaseOrder(
                1L, 1L, List.of(new OrderItemRequest(100L, 10L, 2, new BigDecimal("-10.00"))), "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("negatif");
    }

    @Test
    void approvePurchaseOrder_transitionsDraftToApprovedAndSetsApprover() {
        PurchaseOrder po = new PurchaseOrder();
        po.setId(1L);
        po.setPoNumber("PO-001");
        po.setStatus(PurchaseOrderStatus.DRAFT);

        when(purchaseOrderRepository.findById(1L)).thenReturn(Optional.of(po));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(purchaseOrderRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        PurchaseOrder result = purchaseOrderService.approvePurchaseOrder(1L, "manager");

        assertThat(result.getStatus()).isEqualTo(PurchaseOrderStatus.APPROVED);
        assertThat(result.getApprovedBy()).isEqualTo(actor);
    }

    @Test
    void approvePurchaseOrder_throwsWhenStatusIsNotDraft() {
        PurchaseOrder po = new PurchaseOrder();
        po.setId(1L);
        po.setStatus(PurchaseOrderStatus.APPROVED);
        when(purchaseOrderRepository.findById(1L)).thenReturn(Optional.of(po));

        assertThatThrownBy(() -> purchaseOrderService.approvePurchaseOrder(1L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("DRAFT");
    }

    @Test
    void receivePurchaseOrder_updatesReceivedQtyIncreasesStockAndCreatesMovement() {
        PurchaseOrder po = new PurchaseOrder();
        po.setId(1L);
        po.setPoNumber("PO-002");
        po.setWarehouse(warehouse);
        po.setStatus(PurchaseOrderStatus.APPROVED);

        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setPurchaseOrder(po);
        item.setProduct(product);
        item.setZone(zone);
        item.setOrderedQty(15);
        item.setReceivedQty(0);
        po.getItems().add(item);

        StockBalance balance = new StockBalance();
        balance.setQuantity(10);
        balance.setReservedQuantity(0);

        when(purchaseOrderRepository.findById(1L)).thenReturn(Optional.of(po));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(100L, 1L, 10L)).thenReturn(Optional.of(balance));
        when(purchaseOrderRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        PurchaseOrder result = purchaseOrderService.receivePurchaseOrder(1L, "manager");

        assertThat(result.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
        assertThat(item.getReceivedQty()).isEqualTo(15);
        assertThat(balance.getQuantity()).isEqualTo(25);
        verify(stockMovementRepository).save(any(StockMovement.class));
    }

    @Test
    void receivePurchaseOrder_throwsWhenStatusIsDraft() {
        PurchaseOrder po = new PurchaseOrder();
        po.setId(1L);
        po.setStatus(PurchaseOrderStatus.DRAFT);
        when(purchaseOrderRepository.findById(1L)).thenReturn(Optional.of(po));

        assertThatThrownBy(() -> purchaseOrderService.receivePurchaseOrder(1L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("APPROVED");
    }

    @Test
    void receivePurchaseOrder_throwsWhenProductIsInactive() {
        product.setActive(false);

        PurchaseOrder po = new PurchaseOrder();
        po.setId(1L);
        po.setPoNumber("PO-INACTIVE");
        po.setSupplier(supplier);
        po.setWarehouse(warehouse);
        po.setStatus(PurchaseOrderStatus.APPROVED);

        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setPurchaseOrder(po);
        item.setProduct(product);
        item.setZone(zone);
        item.setOrderedQty(5);
        po.getItems().add(item);

        when(purchaseOrderRepository.findById(1L)).thenReturn(Optional.of(po));

        assertThatThrownBy(() -> purchaseOrderService.receivePurchaseOrder(1L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pasif ürün");

        verify(stockBalanceRepository, never()).save(any());
    }

    @Test
    void cancelPurchaseOrder_throwsWhenAlreadyReceived() {
        PurchaseOrder po = new PurchaseOrder();
        po.setId(1L);
        po.setStatus(PurchaseOrderStatus.RECEIVED);
        when(purchaseOrderRepository.findById(1L)).thenReturn(Optional.of(po));

        assertThatThrownBy(() -> purchaseOrderService.cancelPurchaseOrder(1L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("RECEIVED");
    }

    @Test
    void cancelPurchaseOrder_succeedsForDraftAndApproved() {
        PurchaseOrder poDraft = new PurchaseOrder();
        poDraft.setId(1L);
        poDraft.setPoNumber("PO-D");
        poDraft.setStatus(PurchaseOrderStatus.DRAFT);

        PurchaseOrder poApproved = new PurchaseOrder();
        poApproved.setId(2L);
        poApproved.setPoNumber("PO-A");
        poApproved.setStatus(PurchaseOrderStatus.APPROVED);

        when(purchaseOrderRepository.findById(1L)).thenReturn(Optional.of(poDraft));
        when(purchaseOrderRepository.findById(2L)).thenReturn(Optional.of(poApproved));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(purchaseOrderRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(purchaseOrderService.cancelPurchaseOrder(1L, "manager").getStatus()).isEqualTo(PurchaseOrderStatus.CANCELLED);
        assertThat(purchaseOrderService.cancelPurchaseOrder(2L, "manager").getStatus()).isEqualTo(PurchaseOrderStatus.CANCELLED);
    }

    @Test
    void receivePurchaseOrder_throwsWhenTotalQuantityOverflowsIntegerMax() {
        PurchaseOrder po = new PurchaseOrder();
        po.setId(55L);
        po.setPoNumber("PO-OVF");
        po.setSupplier(supplier);
        po.setWarehouse(warehouse);
        po.setStatus(PurchaseOrderStatus.APPROVED);

        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setPurchaseOrder(po);
        item.setProduct(product);
        item.setZone(zone);
        item.setOrderedQty(10);
        po.getItems().add(item);

        StockBalance balance = new StockBalance();
        balance.setQuantity(Integer.MAX_VALUE - 5);
        balance.setReservedQuantity(0);

        when(purchaseOrderRepository.findById(55L)).thenReturn(Optional.of(po));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(100L, 1L, 10L)).thenReturn(Optional.of(balance));

        assertThatThrownBy(() -> purchaseOrderService.receivePurchaseOrder(55L, "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("maksimum sınırı aşıyor");

        verify(stockBalanceRepository, never()).save(any());
    }
}
