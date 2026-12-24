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
    @WithMockUser(roles = "STAFF")
    void staffCanAccessWarehouseProductStockAndCatalogPages() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/warehouses")).andExpect(status().isOk());
        mockMvc.perform(get("/products")).andExpect(status().isOk());
        mockMvc.perform(get("/stocks")).andExpect(status().isOk());
        mockMvc.perform(get("/movements")).andExpect(status().isOk());
        mockMvc.perform(get("/categories")).andExpect(status().isOk());
        mockMvc.perform(get("/brands")).andExpect(status().isOk());
        mockMvc.perform(get("/shelves")).andExpect(status().isOk());
        mockMvc.perform(get("/shipments")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "STAFF")
    void staffIsForbiddenFromManagerAndAdminPages() throws Exception {
        mockMvc.perform(get("/suppliers")).andExpect(status().isForbidden());
        mockMvc.perform(get("/customers")).andExpect(status().isForbidden());
        mockMvc.perform(get("/purchase-orders")).andExpect(status().isForbidden());
        mockMvc.perform(get("/sales-orders")).andExpect(status().isForbidden());
        mockMvc.perform(get("/audits")).andExpect(status().isForbidden());
        mockMvc.perform(get("/users")).andExpect(status().isForbidden());
        mockMvc.perform(get("/audit-logs")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void managerCanAccessOperationsPages() throws Exception {
        mockMvc.perform(get("/suppliers")).andExpect(status().isOk());
        mockMvc.perform(get("/customers")).andExpect(status().isOk());
        mockMvc.perform(get("/purchase-orders")).andExpect(status().isOk());
        mockMvc.perform(get("/sales-orders")).andExpect(status().isOk());
        mockMvc.perform(get("/audits")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void managerIsForbiddenFromAdminPages() throws Exception {
        mockMvc.perform(get("/users")).andExpect(status().isForbidden());
        mockMvc.perform(get("/audit-logs")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "STAFF")
    void staffIsForbiddenFromDeleteOperations() throws Exception {
        mockMvc.perform(post("/categories/delete/1").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/warehouses/delete/1").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void managerIsForbiddenFromDeleteOperations() throws Exception {
        mockMvc.perform(post("/suppliers/delete/1").with(csrf())).andExpect(status().isForbidden());
        mockMvc.perform(post("/brands/delete/1").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanAccessUsersAndAuditLogs() throws Exception {
        mockMvc.perform(get("/users")).andExpect(status().isOk());
        mockMvc.perform(get("/audit-logs")).andExpect(status().isOk());
    }
}
