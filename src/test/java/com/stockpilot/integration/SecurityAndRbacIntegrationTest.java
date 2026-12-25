package com.stockpilot.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SecurityAndRbacIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void unauthenticatedUserIsRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/warehouses")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/users")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void loginPageIsPubliclyAccessible() throws Exception {
        mockMvc.perform(get("/login")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanAccessInfrastructureAndUserManagementOnly() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/dashboard")).andExpect(status().isOk());
        mockMvc.perform(get("/users")).andExpect(status().isOk());
        mockMvc.perform(get("/audit-logs")).andExpect(status().isOk());
        mockMvc.perform(get("/warehouses")).andExpect(status().isOk());
        mockMvc.perform(get("/shelves")).andExpect(status().isOk());

        mockMvc.perform(post("/warehouses").with(csrf()).param("name", "Yeni Depo").param("location", "Bursa"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminIsForbiddenFromCommercialAndFieldOperations() throws Exception {
        mockMvc.perform(get("/products")).andExpect(status().isForbidden());
        mockMvc.perform(get("/categories")).andExpect(status().isForbidden());
        mockMvc.perform(get("/brands")).andExpect(status().isForbidden());
        mockMvc.perform(get("/suppliers")).andExpect(status().isForbidden());
        mockMvc.perform(get("/customers")).andExpect(status().isForbidden());
        mockMvc.perform(get("/purchase-orders")).andExpect(status().isForbidden());
        mockMvc.perform(get("/sales-orders")).andExpect(status().isForbidden());
        mockMvc.perform(get("/shipments")).andExpect(status().isForbidden());
        mockMvc.perform(get("/audits")).andExpect(status().isForbidden());
        mockMvc.perform(get("/stocks")).andExpect(status().isForbidden());
        mockMvc.perform(get("/movements")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void managerCanAccessCatalogCommercialAuditsAndReadOnlyViews() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/products")).andExpect(status().isOk());
        mockMvc.perform(get("/categories")).andExpect(status().isOk());
        mockMvc.perform(get("/brands")).andExpect(status().isOk());
        mockMvc.perform(get("/suppliers")).andExpect(status().isOk());
        mockMvc.perform(get("/customers")).andExpect(status().isOk());
        mockMvc.perform(get("/purchase-orders")).andExpect(status().isOk());
        mockMvc.perform(get("/sales-orders")).andExpect(status().isOk());
        mockMvc.perform(get("/audits")).andExpect(status().isOk());
        mockMvc.perform(get("/stocks")).andExpect(status().isOk());
        mockMvc.perform(get("/movements")).andExpect(status().isOk());
        mockMvc.perform(get("/warehouses")).andExpect(status().isOk());
        mockMvc.perform(get("/shelves")).andExpect(status().isOk());
        mockMvc.perform(get("/shipments")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void managerIsForbiddenFromAdminAndFieldWriteOperations() throws Exception {
        mockMvc.perform(get("/users")).andExpect(status().isForbidden());
        mockMvc.perform(get("/audit-logs")).andExpect(status().isForbidden());
        mockMvc.perform(post("/stocks/in").with(csrf()).param("warehouseId", "1").param("productId", "1").param("quantity", "1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/stocks/out").with(csrf()).param("warehouseId", "1").param("productId", "1").param("quantity", "1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/stocks/transfer").with(csrf())
                        .param("sourceWarehouseId", "1").param("targetWarehouseId", "2").param("productId", "1").param("quantity", "1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/shipments").with(csrf()).param("trackingNumber", "T1").param("salesOrderId", "1").param("carrier", "C").param("status", "PREPARING"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/warehouses").with(csrf()).param("name", "X").param("location", "Y"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/shelves").with(csrf()).param("code", "S1").param("zone", "Z").param("capacity", "10").param("warehouseId", "1"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "STAFF")
    void staffCanAccessFieldOperationsAndReadOnlyQueries() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/movements")).andExpect(status().isOk());
        mockMvc.perform(get("/shipments")).andExpect(status().isOk());
        mockMvc.perform(get("/stocks")).andExpect(status().isOk());
        mockMvc.perform(get("/products")).andExpect(status().isOk());
        mockMvc.perform(get("/shelves")).andExpect(status().isOk());
        mockMvc.perform(get("/audits")).andExpect(status().isOk());
        mockMvc.perform(get("/warehouses")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "STAFF")
    void staffIsForbiddenFromAdminManagerPagesAndAllDeletes() throws Exception {
        mockMvc.perform(get("/users")).andExpect(status().isForbidden());
        mockMvc.perform(get("/audit-logs")).andExpect(status().isForbidden());
        mockMvc.perform(get("/categories")).andExpect(status().isForbidden());
        mockMvc.perform(get("/brands")).andExpect(status().isForbidden());
        mockMvc.perform(get("/suppliers")).andExpect(status().isForbidden());
        mockMvc.perform(get("/customers")).andExpect(status().isForbidden());
        mockMvc.perform(get("/purchase-orders")).andExpect(status().isForbidden());
        mockMvc.perform(get("/sales-orders")).andExpect(status().isForbidden());

        mockMvc.perform(post("/products").with(csrf()).param("sku", "X").param("name", "Y").param("price", "10"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/warehouses").with(csrf()).param("name", "X").param("location", "Y"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/shelves").with(csrf()).param("code", "S").param("zone", "Z").param("capacity", "10").param("warehouseId", "1"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/audits").with(csrf()).param("auditCode", "A").param("warehouseId", "1").param("auditorName", "N").param("discrepancyCount", "0").param("status", "OPEN"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/warehouses/delete/1").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/products/delete/1").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/categories/delete/1").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/shipments/delete/1").with(csrf())).andExpect(status().isForbidden());
    }
}
