package com.dailymarket.delivery.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.delivery.dto.SetLocationResponse;
import com.dailymarket.delivery.dto.ShipmentResponse;
import com.dailymarket.delivery.dto.ZoneRef;
import com.dailymarket.delivery.service.DeliverySettingsService;
import com.dailymarket.delivery.service.LocationService;
import com.dailymarket.delivery.service.QuoteService;
import com.dailymarket.delivery.service.ShipmentService;
import com.dailymarket.delivery.service.TrackingService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.math.BigDecimal;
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

@WebMvcTest(controllers = {LocationController.class, AdminDeliveryController.class, TrackingController.class})
@ImportAutoConfiguration({PlatformWebConfiguration.class, PlatformSecurityConfiguration.class})
class DeliveryControllersWebTest {

    @Autowired MockMvc mvc;
    @MockitoBean LocationService locations;
    @MockitoBean QuoteService quotes;
    @MockitoBean DeliverySettingsService settings;
    @MockitoBean ShipmentService shipments;
    @MockitoBean TrackingService tracking;

    static JwtRequestPostProcessor as(String sub, String role) {
        return jwt().jwt(j -> j.subject(sub).claim("roles", List.of(role))).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    static JwtRequestPostProcessor staff(String perm) {
        return jwt().jwt(j -> j.subject("9001").claim("roles", List.of("ADMIN")).claim("perms", List.of(perm)))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority(perm));
    }

    @Test
    void setLocationIsOpenToGuestsAndValidated() throws Exception {
        when(locations.setLocation(any(), any())).thenReturn(new SetLocationResponse("Mont Kiara", "KL", "50480",
                new ZoneRef("A", "KL City Centre"), new BigDecimal("8.00"), new BigDecimal("120.00")));
        mvc.perform(put("/me/location").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mont Kiara\",\"area\":\"KL\",\"postcode\":\"50480\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.zone.id").value("A"))
                .andExpect(jsonPath("$.data.freeOver").value(120.00));
        when(locations.setLocation(any(), argThat(r -> r != null && "5048".equals(r.postcode()))))
                .thenThrow(ApiException.validation("postcode", "Postcode should be 5 digits"));
        mvc.perform(put("/me/location").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\",\"postcode\":\"5048\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.postcode").exists());
    }

    @Test
    void adminEndpointsNeedAnAdmin() throws Exception {
        mvc.perform(get("/admin/delivery-settings")).andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/delivery-settings").with(as("1", "CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/delivery-settings").with(as("9001", "ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/delivery-settings").with(staff("settings"))).andExpect(status().isOk());
        mvc.perform(get("/admin/delivery-settings").with(staff("*"))).andExpect(status().isOk());
    }

    @Test
    void assignDriverValidatesTheBody() throws Exception {
        mvc.perform(put("/admin/orders/DM-888801/driver").with(as("9001", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.driverId").exists());
        when(shipments.assignDriver(any(), any())).thenReturn(new ShipmentResponse("DM-888801", "created", null));
        mvc.perform(put("/admin/orders/DM-888801/driver").with(as("9001", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"driverId\":\"drv_1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("DM-888801"));
    }
}