package com.stockpilot.integration;

import com.stockpilot.entity.enums.RoleName;
import com.stockpilot.repository.*;
import com.stockpilot.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    void h2ConsoleRequiresAdminAndHasSameOriginFrameOptions() throws Exception {
        mockMvc.perform(get("/h2-console/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        ResponseEntity<String> loginPage = restTemplate.getForEntity("/login", String.class);
        List<String> initialCookies = loginPage.getHeaders().get(HttpHeaders.SET_COOKIE);
        Matcher csrfMatcher = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(loginPage.getBody());
        assertThat(csrfMatcher.find()).isTrue();

        HttpHeaders loginHeaders = new HttpHeaders();
        loginHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        if (initialCookies != null) {
            initialCookies.forEach(c -> loginHeaders.add(HttpHeaders.COOKIE, c.split(";", 2)[0]));
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("username", "admin");
        form.add("password", "admin123");
        form.add("_csrf", csrfMatcher.group(1));

        ResponseEntity<String> loginResp = restTemplate.postForEntity(
                "/login", new HttpEntity<>(form, loginHeaders), String.class);
        List<String> authCookies = loginResp.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(authCookies).isNotNull();

        HttpHeaders h2Headers = new HttpHeaders();
        authCookies.forEach(c -> h2Headers.add(HttpHeaders.COOKIE, c.split(";", 2)[0]));

        ResponseEntity<String> h2Response = restTemplate.exchange(
                "/h2-console/", HttpMethod.GET, new HttpEntity<>(h2Headers), String.class);
        assertThat(h2Response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(h2Response.getHeaders().getFirst("X-Frame-Options")).isEqualToIgnoringCase("SAMEORIGIN");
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
