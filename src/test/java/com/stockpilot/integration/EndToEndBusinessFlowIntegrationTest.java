package com.stockpilot.integration;

import com.stockpilot.dto.OrderItemRequest;
import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.*;
import com.stockpilot.repository.*;
import com.stockpilot.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class EndToEndBusinessFlowIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private MasterDataService masterDataService;
    @Autowired private StockService stockService;
    @Autowired private PurchaseOrderService purchaseOrderService;
    @Autowired private SalesOrderService salesOrderService;
    @Autowired private ShipmentService shipmentService;

    @Autowired private CategoryRepository categoryRepository;
    @Autowired private UnitOfMeasureRepository unitOfMeasureRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private WarehouseRepository warehouseRepository;
    @Autowired private StorageZoneRepository storageZoneRepository;
    @Autowired private StockBalanceRepository stockBalanceRepository;
    @Autowired private StockMovementRepository stockMovementRepository;
    @Autowired private SupplierRepository supplierRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    private Product createUniqueProduct(String sku) {
        Category cat = categoryRepository.findAll().get(0);
        UnitOfMeasure unit = unitOfMeasureRepository.findAll().get(0);
        return masterDataService.saveProduct(null, sku, "Ürün " + sku, cat.getId(), unit.getId(),
                new BigDecimal("100.00"), new BigDecimal("150.00"), 5, "admin");
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void purchaseOrderFullLifecycleUpdatesStockBalanceMovementAndAudit() throws Exception {
        Product product = createUniqueProduct("SKU-PO-INT-1");
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Supplier supplier = supplierRepository.findAll().get(0);

        mockMvc.perform(post("/purchase-orders")
                        .with(csrf())
                        .param("supplierId", supplier.getId().toString())
                        .param("warehouseId", wh.getId().toString())
                        .param("zoneId", zone.getId().toString())
                        .param("productId", product.getId().toString())
                        .param("quantity", "30"))
                .andExpect(status().is3xxRedirection());

        PurchaseOrder createdPo = purchaseOrderService.findAll().stream()
                .filter(po -> po.getItems().stream().anyMatch(i -> i.getProduct().getId().equals(product.getId())))
                .findFirst().orElseThrow();

        mockMvc.perform(post("/purchase-orders/" + createdPo.getId() + "/approve").with(csrf()))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(post("/purchase-orders/" + createdPo.getId() + "/receive").with(csrf()))
                .andExpect(status().is3xxRedirection());

        PurchaseOrder received = purchaseOrderService.findById(createdPo.getId());
        assertThat(received.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);

        StockBalance balance = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(product.getId(), wh.getId(), zone.getId())
                .orElseThrow();
        assertThat(balance.getQuantity()).isEqualTo(30);

        assertThat(stockMovementRepository.findByProductIdOrderByCreatedAtDesc(product.getId()))
                .anyMatch(m -> m.getMovementType() == MovementType.IN && m.getQuantity() == 30);
        assertThat(auditLogRepository.findByActorUsernameOrderByCreatedAtDesc("manager"))
                .anyMatch(a -> "RECEIVE_PO".equals(a.getAction()));
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void salesOrderAndShipmentFullLifecycle() throws Exception {
        Product product = createUniqueProduct("SKU-SO-INT-1");
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Customer customer = customerRepository.findAll().get(0);

        stockService.recordManualMovement(product.getId(), wh.getId(), zone.getId(), MovementType.IN, 50, "Seed", "manager");

        mockMvc.perform(post("/sales-orders")
                        .with(csrf())
                        .param("customerId", customer.getId().toString())
                        .param("warehouseId", wh.getId().toString())
                        .param("zoneId", zone.getId().toString())
                        .param("productId", product.getId().toString())
                        .param("quantity", "12"))
                .andExpect(status().is3xxRedirection());

        SalesOrder so = salesOrderService.findAll().stream()
                .filter(o -> o.getItems().stream().anyMatch(i -> i.getProduct().getId().equals(product.getId())))
                .findFirst().orElseThrow();

        mockMvc.perform(post("/sales-orders/" + so.getId() + "/approve").with(csrf()))
                .andExpect(status().is3xxRedirection());

        StockBalance afterApprove = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(product.getId(), wh.getId(), zone.getId()).orElseThrow();
        assertThat(afterApprove.getReservedQuantity()).isEqualTo(12);
        assertThat(afterApprove.getAvailableQuantity()).isEqualTo(38);

        Shipment shipment = shipmentRepository.findBySalesOrderId(so.getId()).orElseThrow();
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.PREPARING);

        mockMvc.perform(post("/shipments/" + shipment.getId() + "/ship")
                        .with(csrf())
                        .param("carrier", "MNG Kargo")
                        .param("trackingNo", "MNG-555"))
                .andExpect(status().is3xxRedirection());

        StockBalance afterShip = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(product.getId(), wh.getId(), zone.getId()).orElseThrow();
        assertThat(afterShip.getQuantity()).isEqualTo(38);
        assertThat(afterShip.getReservedQuantity()).isEqualTo(0);

        mockMvc.perform(post("/shipments/" + shipment.getId() + "/deliver").with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertThat(shipmentService.findById(shipment.getId()).getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
        assertThat(salesOrderService.findById(so.getId()).getStatus()).isEqualTo(SalesOrderStatus.DELIVERED);
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void cancellingInTransitShipmentRestoresStockAndCreatesReturnMovement() throws Exception {
        Product product = createUniqueProduct("SKU-RET-INT-1");
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Customer customer = customerRepository.findAll().get(0);

        stockService.recordManualMovement(product.getId(), wh.getId(), zone.getId(), MovementType.IN, 40, "Seed", "manager");
        SalesOrder so = salesOrderService.createSalesOrder(customer.getId(), wh.getId(),
                List.of(new OrderItemRequest(product.getId(), zone.getId(), 10, null)), "manager");
        salesOrderService.approveSalesOrder(so.getId(), "manager");
        Shipment shipment = shipmentRepository.findBySalesOrderId(so.getId()).orElseThrow();
        shipmentService.shipOrder(shipment.getId(), "Aras", "AR-111", "manager");

        mockMvc.perform(post("/shipments/" + shipment.getId() + "/cancel")
                        .with(csrf())
                        .param("physicallyReturned", "true"))
                .andExpect(status().is3xxRedirection());

        StockBalance restored = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(product.getId(), wh.getId(), zone.getId()).orElseThrow();
        assertThat(restored.getQuantity()).isEqualTo(40);
        assertThat(stockMovementRepository.findByProductIdOrderByCreatedAtDesc(product.getId()))
                .anyMatch(m -> m.getMovementType() == MovementType.RETURN && m.getQuantity() == 10);
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void cancellingApprovedSalesOrderReleasesReservedStock() throws Exception {
        Product product = createUniqueProduct("SKU-CANC-SO-1");
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Customer customer = customerRepository.findAll().get(0);

        stockService.recordManualMovement(product.getId(), wh.getId(), zone.getId(), MovementType.IN, 25, "Seed", "manager");
        SalesOrder so = salesOrderService.createSalesOrder(customer.getId(), wh.getId(),
                List.of(new OrderItemRequest(product.getId(), zone.getId(), 10, null)), "manager");
        salesOrderService.approveSalesOrder(so.getId(), "manager");

        mockMvc.perform(post("/sales-orders/" + so.getId() + "/cancel").with(csrf()))
                .andExpect(status().is3xxRedirection());

        StockBalance bal = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(product.getId(), wh.getId(), zone.getId()).orElseThrow();
        assertThat(bal.getReservedQuantity()).isEqualTo(0);
        assertThat(bal.getAvailableQuantity()).isEqualTo(25);
        assertThat(shipmentRepository.findBySalesOrderId(so.getId()).orElseThrow().getStatus())
                .isEqualTo(ShipmentStatus.CANCELLED);
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void atomicStockTransferPostUpdatesSourceAndTargetAndWritesMovements() throws Exception {
        Product product = createUniqueProduct("SKU-TRF-INT-1");
        Warehouse srcWh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        Warehouse dstWh = warehouseRepository.findByCode("WH-ANK").orElseThrow();
        StorageZone srcZone = storageZoneRepository.findByWarehouseId(srcWh.getId()).get(0);
        StorageZone dstZone = storageZoneRepository.findByWarehouseId(dstWh.getId()).get(0);

        stockService.recordManualMovement(product.getId(), srcWh.getId(), srcZone.getId(), MovementType.IN, 50, "Seed", "manager");

        mockMvc.perform(post("/stocks/transfer")
                        .with(csrf())
                        .param("productId", product.getId().toString())
                        .param("sourceWarehouseId", srcWh.getId().toString())
                        .param("sourceZoneId", srcZone.getId().toString())
                        .param("targetWarehouseId", dstWh.getId().toString())
                        .param("targetZoneId", dstZone.getId().toString())
                        .param("quantity", "18")
                        .param("note", "Ankara transferi"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/stocks"));

        StockBalance srcBal = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(product.getId(), srcWh.getId(), srcZone.getId()).orElseThrow();
        StockBalance dstBal = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(product.getId(), dstWh.getId(), dstZone.getId()).orElseThrow();

        assertThat(srcBal.getQuantity()).isEqualTo(32);
        assertThat(dstBal.getQuantity()).isEqualTo(18);
        assertThat(stockMovementRepository.findByProductIdOrderByCreatedAtDesc(product.getId()))
                .anyMatch(m -> m.getMovementType() == MovementType.TRANSFER_OUT && m.getQuantity() == 18)
                .anyMatch(m -> m.getMovementType() == MovementType.TRANSFER_IN && m.getQuantity() == 18);
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void manualOutWithInsufficientStockFlashesErrorAndDoesNotDeduct() throws Exception {
        Product product = createUniqueProduct("SKU-ERR-INT-1");
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);

        stockService.recordManualMovement(product.getId(), wh.getId(), zone.getId(), MovementType.IN, 5, "Seed", "manager");

        mockMvc.perform(post("/stocks/movement")
                        .with(csrf())
                        .param("productId", product.getId().toString())
                        .param("warehouseId", wh.getId().toString())
                        .param("zoneId", zone.getId().toString())
                        .param("movementType", "OUT")
                        .param("quantity", "20"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        StockBalance bal = stockBalanceRepository
                .findByProductIdAndWarehouseIdAndZoneId(product.getId(), wh.getId(), zone.getId()).orElseThrow();
        assertThat(bal.getQuantity()).isEqualTo(5);
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void productCreateAndEditPersistsToDatabase() throws Exception {
        Category cat = categoryRepository.findAll().get(0);
        UnitOfMeasure unit = unitOfMeasureRepository.findAll().get(0);

        mockMvc.perform(post("/products/save")
                        .with(csrf())
                        .param("sku", "SKU-WEB-900")
                        .param("name", "Web Test Ürünü")
                        .param("categoryId", cat.getId().toString())
                        .param("unitId", unit.getId().toString())
                        .param("unitCost", "40.00")
                        .param("salePrice", "75.00")
                        .param("minStockLevel", "10"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/products"));

        Product saved = productRepository.findBySku("SKU-WEB-900").orElseThrow();
        assertThat(saved.getName()).isEqualTo("Web Test Ürünü");

        mockMvc.perform(post("/products/save")
                        .with(csrf())
                        .param("id", saved.getId().toString())
                        .param("sku", "SKU-WEB-900")
                        .param("name", "Web Test Ürünü Güncel")
                        .param("categoryId", cat.getId().toString())
                        .param("unitId", unit.getId().toString())
                        .param("unitCost", "45.00")
                        .param("salePrice", "80.00")
                        .param("minStockLevel", "12"))
                .andExpect(status().is3xxRedirection());

        Product updated = productRepository.findBySku("SKU-WEB-900").orElseThrow();
        assertThat(updated.getName()).isEqualTo("Web Test Ürünü Güncel");
        assertThat(updated.getMinStockLevel()).isEqualTo(12);
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void warehouseAndZoneCreationPersistsToDatabase() throws Exception {
        mockMvc.perform(post("/warehouses")
                        .with(csrf())
                        .param("code", "WH-BUR")
                        .param("name", "Bursa Deposu")
                        .param("city", "Bursa")
                        .param("address", "Nilüfer OSB")
                        .param("capacity", "1500"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/warehouses"));

        Warehouse wh = warehouseRepository.findByCode("WH-BUR").orElseThrow();

        mockMvc.perform(post("/zones")
                        .with(csrf())
                        .param("warehouseId", wh.getId().toString())
                        .param("zoneCode", "BUR-DRY-1")
                        .param("zoneType", "DRY"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/zones"));

        assertThat(storageZoneRepository.findByWarehouseIdAndZoneCode(wh.getId(), "BUR-DRY-1")).isPresent();
    }

    @Test
    @WithMockUser(username = "staff", roles = {"STAFF"})
    void dashboardRendersWithSummaryAttributes() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(model().attributeExists("summary"));
    }
}
