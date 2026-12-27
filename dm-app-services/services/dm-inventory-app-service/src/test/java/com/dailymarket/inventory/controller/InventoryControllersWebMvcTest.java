package com.dailymarket.inventory.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.inventory.dto.InventoryDtos.Availability;
import com.dailymarket.inventory.dto.InventoryDtos.Counts;
import com.dailymarket.inventory.dto.InventoryDtos.InventoryPage;
import com.dailymarket.inventory.dto.InventoryDtos.InventoryUpdateResult;
import com.dailymarket.inventory.dto.InventoryDtos.StockAlertView;
import com.dailymarket.inventory.service.AdminInventoryService;
import com.dailymarket.inventory.service.AvailabilityService;
import com.dailymarket.inventory.service.StockAlertService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {InternalInventoryController.class, AdminInventoryController.class, StockAlertController.class})
@ImportAutoConfiguration({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
class InventoryControllersWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AvailabilityService availability;
    @MockitoBean
    AdminInventoryService admin;
    @MockitoBean
    StockAlertService alerts;

    private static JwtRequestPostProcessor as(String sub, String role) {
        return jwt().jwt(j -> j.subject(sub).claim("roles", List.of(role))).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void availabilityContract() throws Exception {
        when(availability.check(anyList())).thenReturn(List.of(new Availability(4L, 5L, "each", 18, true, false)));
        mvc.perform(post("/internal/availability").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\":[{\"productId\":4,\"variantId\":5,\"quantity\":2}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].available").value(18))
                .andExpect(jsonPath("$.data[0].inStock").value(true));
    }

    @Test
    void availabilityNeedsLines() throws Exception {
        mvc.perform(post("/internal/availability").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void stockAlertsAreForCustomers() throws Exception {
        mvc.perform(post("/products/red-snapper/stock-alerts")).andExpect(status().isUnauthorized());
        when(alerts.subscribe(eq(1L), eq("red-snapper"), any())).thenReturn(new StockAlertView("red-snapper", true, List.of("email")));
        mvc.perform(post("/products/red-snapper/stock-alerts").with(as("1", "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"channels\":[\"email\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.subscribed").value(true));
        mvc.perform(delete("/products/red-snapper/stock-alerts").with(as("1", "CUSTOMER"))).andExpect(status().isNoContent());
        verify(alerts).unsubscribe(1L, "red-snapper");
    }

    @Test
    void badChannelIsRejected() throws Exception {
        mvc.perform(post("/products/red-snapper/stock-alerts").with(as("1", "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"channels\":[\"pigeon\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminInventoryNeedsStaff() throws Exception {
        mvc.perform(get("/admin/inventory").with(as("1", "CUSTOMER"))).andExpect(status().isForbidden());
        when(admin.list(any(), eq("low"), any(), any(), eq(5))).thenReturn(new InventoryPage(List.of(),
                new InventoryPage.Meta(1, 20, 0, 5, new Counts(12, 2, 1, 3))));
        mvc.perform(get("/admin/inventory").param("show", "low").param("lowThreshold", "5").with(as("9001", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.lowThreshold").value(5))
                .andExpect(jsonPath("$.meta.counts.waiting").value(3));
    }

    @Test
    void adminInventoryNeedsTheCatalogPermission() throws Exception {
        JwtRequestPostProcessor marketingOnly = jwt().jwt(j -> j.subject("9002").claim("roles", List.of("ADMIN"))
                .claim("perms", List.of("marketing"))).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        mvc.perform(get("/admin/inventory").with(marketingOnly)).andExpect(status().isForbidden());
    }

    @Test
    void adminUpdate() throws Exception {
        when(admin.update(eq("sea-bass"), any(), any())).thenReturn(new InventoryUpdateResult("sea-bass", 20, 2, "small", "mont-kiara"));
        mvc.perform(patch("/admin/inventory/sea-bass").with(as("9001", "ADMIN")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":\"small\",\"stock\":20,\"reason\":\"Restock from supplier\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productId").value("sea-bass"))
                .andExpect(jsonPath("$.data.stock").value(20))
                .andExpect(jsonPath("$.data.alertsSent").value(2));
    }
}
