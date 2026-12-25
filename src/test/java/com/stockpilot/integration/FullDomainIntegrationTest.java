package com.stockpilot.integration;

import com.stockpilot.repository.AppUserRepository;
import com.stockpilot.repository.AuditLogRepository;
import com.stockpilot.repository.BrandRepository;
import com.stockpilot.repository.CategoryRepository;
import com.stockpilot.repository.CustomerRepository;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.PurchaseOrderRepository;
import com.stockpilot.repository.SalesOrderRepository;
import com.stockpilot.repository.ShelfRepository;
import com.stockpilot.repository.ShipmentRepository;
import com.stockpilot.repository.StockAuditRepository;
import com.stockpilot.repository.StockMovementRepository;
import com.stockpilot.repository.StockRepository;
import com.stockpilot.repository.SupplierRepository;
import com.stockpilot.repository.WarehouseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "manager", roles = "MANAGER")
class FullDomainIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private WarehouseRepository warehouseRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private StockRepository stockRepository;
    @Autowired private StockMovementRepository stockMovementRepository;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private BrandRepository brandRepository;
    @Autowired private SupplierRepository supplierRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private ShelfRepository shelfRepository;
    @Autowired private PurchaseOrderRepository purchaseOrderRepository;
    @Autowired private SalesOrderRepository salesOrderRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private StockAuditRepository stockAuditRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @Test
    void allFifteenTablesAreSeededOnStartup() {
        assertThat(warehouseRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(productRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(stockRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(stockMovementRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(appUserRepository.count()).isGreaterThanOrEqualTo(3);
        assertThat(categoryRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(brandRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(supplierRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(customerRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(shelfRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(purchaseOrderRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(salesOrderRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(shipmentRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(stockAuditRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(auditLogRepository.count()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void postCategoryPersistsInH2AndLogsAudit() throws Exception {
        long before = categoryRepository.count();
        long logsBefore = auditLogRepository.count();

        mockMvc.perform(post("/categories")
                        .with(csrf())
                        .param("name", "Endüstriyel Sensör")
                        .param("description", "RFID okuyucu"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/categories"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(categoryRepository.count()).isEqualTo(before + 1);
        assertThat(auditLogRepository.count()).isEqualTo(logsBefore + 1);
    }

    @Test
    void postBrandPersistsInH2() throws Exception {
        long before = brandRepository.count();

        mockMvc.perform(post("/brands")
                        .with(csrf())
                        .param("name", "Datalogic")
                        .param("country", "İtalya"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/brands"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(brandRepository.count()).isEqualTo(before + 1);
    }

    @Test
    void postSupplierPersistsInH2() throws Exception {
        long before = supplierRepository.count();

        mockMvc.perform(post("/suppliers")
                        .with(csrf())
                        .param("name", "Karadeniz Tedarik")
                        .param("contactEmail", "info@karadeniz.com")
                        .param("phone", "0462 111 2233")
                        .param("address", "Trabzon"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/suppliers"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(supplierRepository.count()).isEqualTo(before + 1);
    }

    @Test
    void postCustomerPersistsInH2() throws Exception {
        long before = customerRepository.count();

        mockMvc.perform(post("/customers")
                        .with(csrf())
                        .param("name", "Akdeniz Perakende")
                        .param("email", "satis@akdeniz.com")
                        .param("phone", "0242 222 3344")
                        .param("city", "Antalya"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/customers"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(customerRepository.count()).isEqualTo(before + 1);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void postShelfLinksToWarehouseAndPersistsInH2() throws Exception {
        long before = shelfRepository.count();
        Long warehouseId = warehouseRepository.findAll().getFirst().getId();

        mockMvc.perform(post("/shelves")
                        .with(csrf())
                        .param("code", "C-03-01")
                        .param("zone", "C Blok")
                        .param("capacity", "300")
                        .param("warehouseId", warehouseId.toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shelves"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(shelfRepository.count()).isEqualTo(before + 1);
    }

    @Test
    void postPurchaseOrderPersistsInH2() throws Exception {
        long before = purchaseOrderRepository.count();
        Long supplierId = supplierRepository.findAll().getFirst().getId();
        Long warehouseId = warehouseRepository.findAll().getFirst().getId();

        mockMvc.perform(post("/purchase-orders")
                        .with(csrf())
                        .param("orderNumber", "PO-TEST-901")
                        .param("supplierId", supplierId.toString())
                        .param("warehouseId", warehouseId.toString())
                        .param("status", "PENDING")
                        .param("totalAmount", "12500.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/purchase-orders"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(purchaseOrderRepository.count()).isEqualTo(before + 1);
    }

    @Test
    void postSalesOrderPersistsInH2() throws Exception {
        long before = salesOrderRepository.count();
        Long customerId = customerRepository.findAll().getFirst().getId();
        Long warehouseId = warehouseRepository.findAll().getFirst().getId();

        mockMvc.perform(post("/sales-orders")
                        .with(csrf())
                        .param("orderNumber", "SO-TEST-901")
                        .param("customerId", customerId.toString())
                        .param("warehouseId", warehouseId.toString())
                        .param("status", "CONFIRMED")
                        .param("totalAmount", "8900.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sales-orders"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(salesOrderRepository.count()).isEqualTo(before + 1);
    }

    @Test
    @WithMockUser(username = "staff", roles = "STAFF")
    void postShipmentPersistsInH2() throws Exception {
        long before = shipmentRepository.count();
        Long salesOrderId = salesOrderRepository.findAll().getFirst().getId();

        mockMvc.perform(post("/shipments")
                        .with(csrf())
                        .param("trackingNumber", "TRK-TEST-901")
                        .param("salesOrderId", salesOrderId.toString())
                        .param("carrier", "DHL")
                        .param("status", "PREPARING"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/shipments"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(shipmentRepository.count()).isEqualTo(before + 1);
    }

    @Test
    void postStockAuditPersistsInH2() throws Exception {
        long before = stockAuditRepository.count();
        Long warehouseId = warehouseRepository.findAll().getFirst().getId();

        mockMvc.perform(post("/audits")
                        .with(csrf())
                        .param("auditCode", "AUD-TEST-901")
                        .param("warehouseId", warehouseId.toString())
                        .param("auditorName", "Test Denetçi")
                        .param("discrepancyCount", "0")
                        .param("status", "COMPLETED"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/audits"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(stockAuditRepository.count()).isEqualTo(before + 1);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void postUserPersistsInH2AndEncodesPassword() throws Exception {
        long before = appUserRepository.count();

        mockMvc.perform(post("/users")
                        .with(csrf())
                        .param("username", "yeniuser")
                        .param("password", "secret123")
                        .param("fullName", "Yeni Kullanıcı")
                        .param("role", "STAFF"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/users"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(appUserRepository.count()).isEqualTo(before + 1);
        var savedUser = appUserRepository.findByUsername("yeniuser").orElseThrow();
        assertThat(savedUser.getPassword()).startsWith("$2");
    }
}
