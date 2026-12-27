package com.dailymarket.customer.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.customer.dto.AccountDtos.InternalCustomer;
import com.dailymarket.customer.dto.AccountDtos.InternalLocation;
import com.dailymarket.customer.dto.AccountDtos.LocationRequest;
import com.dailymarket.customer.service.AccountService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = InternalCustomerController.class)
@ImportAutoConfiguration({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
@TestPropertySource(properties = "spring.mvc.problemdetails.enabled=false")
class InternalCustomerControllerWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountService account;

    @Test
    void getIncludesLocation() throws Exception {
        when(account.internal(1L)).thenReturn(new InternalCustomer(1L, "John Daily", null, null, "en", "active",
                new InternalLocation("50480", null, "Mont Kiara")));
        mvc.perform(get("/internal/customers/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.location.postcode").value("50480"))
                .andExpect(jsonPath("$.data.location.label").value("Mont Kiara"));
    }

    @Test
    void putLocationAnswers204() throws Exception {
        mvc.perform(put("/internal/customers/1/location").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postcode\":\"47301\",\"zoneId\":\"B\",\"label\":\"Ara Damansara\"}"))
                .andExpect(status().isNoContent());
        verify(account).setLocation(1L, new LocationRequest("47301", "B", "Ara Damansara"));
    }

    @Test
    void badPostcodeIs400() throws Exception {
        mvc.perform(put("/internal/customers/1/location").contentType(MediaType.APPLICATION_JSON).content("{\"postcode\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.postcode").value("Postcode should be 5 digits"));
        verifyNoInteractions(account);
    }

    @Test
    void unknownCustomerIs404() throws Exception {
        doThrow(ApiException.notFound("customer", "usr_42")).when(account).setLocation(eq(42L), any());
        mvc.perform(put("/internal/customers/42/location").contentType(MediaType.APPLICATION_JSON).content("{\"postcode\":\"50480\"}"))
                .andExpect(status().isNotFound());
    }
}
