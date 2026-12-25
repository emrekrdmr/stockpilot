package com.stockpilot.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(roles = "STAFF")
class StockControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void indexPageRendersSeededData() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("StockPilot")))
                .andExpect(content().string(containsString("Depo Saha Operasyon Özeti (STAFF)")))
                .andExpect(content().string(containsString("Merkez Depo")))
                .andExpect(content().string(containsString("Şube Depo")))
                .andExpect(content().string(not(containsString("action=\"/stocks/transfer\""))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminDashboardRendersAdminMetricsOnly() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sistem &amp; Altyapı Özeti (ADMIN)")))
                .andExpect(content().string(containsString("Tüm Logları Gör")));
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void managerDashboardRendersManagerMetricsOnly() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Katalog &amp; Ticari Planlama Özeti (MANAGER)")))
                .andExpect(content().string(containsString("Toplam Stok Değeri")));
    }

    @Test
    void transferWithInsufficientStockSetsErrorFlashAttribute() throws Exception {
        mockMvc.perform(post("/stocks/transfer")
                        .with(csrf())
                        .param("sourceWarehouseId", "2")
                        .param("targetWarehouseId", "1")
                        .param("productId", "1")
                        .param("quantity", "9999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attributeExists("errorMessage"));
    }
}
