package com.stockpilot.integration;

import com.stockpilot.dto.OrderItemRequest;
import com.stockpilot.entity.Product;
import com.stockpilot.entity.StorageZone;
import com.stockpilot.entity.Warehouse;
import com.stockpilot.repository.*;
import com.stockpilot.service.PurchaseOrderService;
import com.stockpilot.service.SalesOrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RoleAuthorizationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private PurchaseOrderService purchaseOrderService;
    @Autowired private SalesOrderService salesOrderService;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private SupplierRepository supplierRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private WarehouseRepository warehouseRepository;
    @Autowired private StorageZoneRepository storageZoneRepository;
    @Autowired private ProductRepository productRepository;

    @Test
    @WithMockUser(username = "staff", roles = {"STAFF"})
    void staffCannotAccessAdminPages() throws Exception {
        mockMvc.perform(get("/users")).andExpect(status().isForbidden());
        mockMvc.perform(get("/audit-logs")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void managerCannotAccessAdminPages() throws Exception {
        mockMvc.perform(get("/users")).andExpect(status().isForbidden());
        mockMvc.perform(get("/audit-logs")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void adminCanAccessUsersAndAuditLogs() throws Exception {
        mockMvc.perform(get("/users")).andExpect(status().isOk());
        mockMvc.perform(get("/audit-logs")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void managerCanApprovePurchaseOrder() throws Exception {
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Product product = productRepository.findAll().get(0);
        Long supplierId = supplierRepository.findAll().get(0).getId();

        var po = purchaseOrderService.createPurchaseOrder(supplierId, wh.getId(),
                List.of(new OrderItemRequest(product.getId(), zone.getId(), 5, null)), "staff");

        mockMvc.perform(post("/purchase-orders/" + po.getId() + "/approve").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/purchase-orders"));
    }

    @Test
    @WithMockUser(username = "staff", roles = {"STAFF"})
    void staffCannotApprovePurchaseOrSalesOrder() throws Exception {
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Product product = productRepository.findAll().get(0);
        Long supplierId = supplierRepository.findAll().get(0).getId();
        Long customerId = customerRepository.findAll().get(0).getId();

        var po = purchaseOrderService.createPurchaseOrder(supplierId, wh.getId(),
                List.of(new OrderItemRequest(product.getId(), zone.getId(), 2, null)), "staff");
        var so = salesOrderService.createSalesOrder(customerId, wh.getId(),
                List.of(new OrderItemRequest(product.getId(), zone.getId(), 1, null)), "staff");

        mockMvc.perform(post("/purchase-orders/" + po.getId() + "/approve").with(csrf()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/purchase-orders/" + po.getId() + "/cancel").with(csrf()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/sales-orders/" + so.getId() + "/approve").with(csrf()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/sales-orders/" + so.getId() + "/cancel").with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "staff", roles = {"STAFF"})
    void staffCannotCancelShipment() throws Exception {
        Long shipmentId = shipmentRepository.findAll().get(0).getId();

        mockMvc.perform(post("/shipments/" + shipmentId + "/cancel").with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "staff", roles = {"STAFF"})
    void staffCannotForgeReturnOrTransferMovementTypeOrAccessH2Console() throws Exception {
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Product product = productRepository.findAll().get(0);

        mockMvc.perform(post("/stocks/movement")
                        .with(csrf())
                        .param("productId", product.getId().toString())
                        .param("warehouseId", wh.getId().toString())
                        .param("zoneId", zone.getId().toString())
                        .param("movementType", "RETURN")
                        .param("quantity", "5"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/h2-console/")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "staff", roles = {"STAFF"})
    void staffCannotPerformStockAdjustment() throws Exception {
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Product product = productRepository.findAll().get(0);

        mockMvc.perform(post("/stocks/movement")
                        .with(csrf())
                        .param("productId", product.getId().toString())
                        .param("warehouseId", wh.getId().toString())
                        .param("zoneId", zone.getId().toString())
                        .param("movementType", "ADJUSTMENT")
                        .param("quantity", "5"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "staff", roles = {"STAFF"})
    void staffCannotAccessMasterDataGetOrPostEndpoints() throws Exception {
        mockMvc.perform(get("/products")).andExpect(status().isForbidden());
        mockMvc.perform(get("/categories")).andExpect(status().isForbidden());
        mockMvc.perform(get("/warehouses")).andExpect(status().isForbidden());
        mockMvc.perform(get("/zones")).andExpect(status().isForbidden());
        mockMvc.perform(get("/suppliers")).andExpect(status().isForbidden());
        mockMvc.perform(get("/customers")).andExpect(status().isForbidden());

        mockMvc.perform(post("/products/save").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/categories").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/warehouses").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/zones").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/suppliers").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/customers").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "manager", roles = {"MANAGER"})
    void managerCanAccessAllMasterDataPages() throws Exception {
        mockMvc.perform(get("/products")).andExpect(status().isOk());
        mockMvc.perform(get("/categories")).andExpect(status().isOk());
        mockMvc.perform(get("/warehouses")).andExpect(status().isOk());
        mockMvc.perform(get("/zones")).andExpect(status().isOk());
        mockMvc.perform(get("/suppliers")).andExpect(status().isOk());
        mockMvc.perform(get("/customers")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "staff", roles = {"STAFF"})
    void staffCannotForgeTransferInMovementType() throws Exception {
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Product product = productRepository.findAll().get(0);

        mockMvc.perform(post("/stocks/movement")
                        .with(csrf())
                        .param("productId", product.getId().toString())
                        .param("warehouseId", wh.getId().toString())
                        .param("zoneId", zone.getId().toString())
                        .param("movementType", "TRANSFER_IN")
                        .param("quantity", "5"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "staff", roles = {"STAFF"})
    void staffCannotForgeTransferOutMovementType() throws Exception {
        Warehouse wh = warehouseRepository.findByCode("WH-IST").orElseThrow();
        StorageZone zone = storageZoneRepository.findByWarehouseId(wh.getId()).get(0);
        Product product = productRepository.findAll().get(0);

        mockMvc.perform(post("/stocks/movement")
                        .with(csrf())
                        .param("productId", product.getId().toString())
                        .param("warehouseId", wh.getId().toString())
                        .param("zoneId", zone.getId().toString())
                        .param("movementType", "TRANSFER_OUT")
                        .param("quantity", "5"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void invalidPathVariableOrMissingParamReturns400BadRequest() throws Exception {
        mockMvc.perform(get("/products/form/invalid-id"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/stocks/movement")
                        .with(csrf())
                        .param("productId", "1"))
                .andExpect(status().isBadRequest());
    }
}
