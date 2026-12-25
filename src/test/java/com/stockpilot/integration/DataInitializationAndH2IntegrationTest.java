package com.stockpilot.integration;

import com.stockpilot.entity.enums.RoleName;
import com.stockpilot.repository.*;
import com.stockpilot.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class DataInitializationAndH2IntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestRestTemplate restTemplate;
    @Autowired private UserService userService;

    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private WarehouseRepository warehouseRepository;
    @Autowired private StorageZoneRepository storageZoneRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private UnitOfMeasureRepository unitOfMeasureRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private StockBalanceRepository stockBalanceRepository;
    @Autowired private StockMovementRepository stockMovementRepository;
    @Autowired private SupplierRepository supplierRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private PurchaseOrderRepository purchaseOrderRepository;
    @Autowired private PurchaseOrderItemRepository purchaseOrderItemRepository;
    @Autowired private SalesOrderRepository salesOrderRepository;
    @Autowired private SalesOrderItemRepository salesOrderItemRepository;
    @Autowired private ShipmentRepository shipmentRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @Test
    void allSeventeenTablesArePopulatedOnStartup() {
        assertThat(roleRepository.count()).isGreaterThan(0);
        assertThat(userRepository.count()).isGreaterThan(0);
        assertThat(warehouseRepository.count()).isGreaterThan(0);
        assertThat(storageZoneRepository.count()).isGreaterThan(0);
        assertThat(categoryRepository.count()).isGreaterThan(0);
        assertThat(unitOfMeasureRepository.count()).isGreaterThan(0);
        assertThat(productRepository.count()).isGreaterThan(0);
        assertThat(stockBalanceRepository.count()).isGreaterThan(0);
        assertThat(stockMovementRepository.count()).isGreaterThan(0);
        assertThat(supplierRepository.count()).isGreaterThan(0);
        assertThat(customerRepository.count()).isGreaterThan(0);
        assertThat(purchaseOrderRepository.count()).isGreaterThan(0);
        assertThat(purchaseOrderItemRepository.count()).isGreaterThan(0);
        assertThat(salesOrderRepository.count()).isGreaterThan(0);
        assertThat(salesOrderItemRepository.count()).isGreaterThan(0);
        assertThat(shipmentRepository.count()).isGreaterThan(0);
        assertThat(auditLogRepository.count()).isGreaterThan(0);
    }

    @Test
    void h2ConsoleIsAccessibleAnonymouslyWithSameOriginFrameOptions() {
        ResponseEntity<String> response = restTemplate.getForEntity("/h2-console/", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getFirst("X-Frame-Options")).isEqualToIgnoringCase("SAMEORIGIN");
    }

    @Test
    void unauthenticatedRequestsRedirectToLogin() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(get("/products"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void formLoginSucceedsForAdminAndStaff() throws Exception {
        mockMvc.perform(formLogin("/login").user("admin").password("admin123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));

        mockMvc.perform(formLogin("/login").user("staff").password("staff123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void inactiveUserCannotLogin() throws Exception {
        var inactiveUser = userService.createUser("pasif_test", "pass123", "Pasif Kullanıcı",
                "pasif_test@stockpilot.com", RoleName.STAFF, "admin");
        userService.toggleActive(inactiveUser.getId(), false, "admin");

        mockMvc.perform(formLogin("/login").user("pasif_test").password("pass123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));
    }
}
