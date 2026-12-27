package com.dailymarket.customer.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.customer.dto.AccountDtos.CookieResponse;
import com.dailymarket.customer.dto.AccountDtos.MeResponse;
import com.dailymarket.customer.dto.AddressDtos.AddressResponse;
import com.dailymarket.customer.service.AccountService;
import com.dailymarket.customer.service.AddressService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {AccountController.class, AddressController.class})
@ImportAutoConfiguration({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
@TestPropertySource(properties = {"dm.security.public-paths=PUT /me/cookie-consent", "spring.mvc.problemdetails.enabled=false"})
class AccountControllerWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountService account;

    @MockitoBean
    AddressService addresses;

    static JwtRequestPostProcessor customer(long id) {
        return jwt().jwt(j -> j.subject(String.valueOf(id)).claim("roles", List.of("CUSTOMER")))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    static JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("9001").claim("roles", List.of("ADMIN")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    @Test
    void meNeedsAToken() throws Exception {
        mvc.perform(get("/me")).andExpect(status().isUnauthorized());
        verifyNoInteractions(account);
    }

    @Test
    void staffCantUseTheShopperAccount() throws Exception {
        mvc.perform(get("/me").with(admin()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void meReturnsTheCallersProfile() throws Exception {
        when(account.me(1L)).thenReturn(MeResponse.builder().id("usr_1").name("John Daily").lang("en").build());
        mvc.perform(get("/me").with(customer(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("usr_1"))
                .andExpect(jsonPath("$.data.name").value("John Daily"));
    }

    @Test
    void addressValidationErrorsAreRenderedWithFields() throws Exception {
        when(addresses.save(eq(1L), eq("new"), any())).thenThrow(
                com.dailymarket.platform.error.ApiException.validation(java.util.Map.of("postcode", "Postcode should be 5 digits")));
        String body = """
                {"label":"Home","fullName":"John","phone":"0102486720","line1":"x","city":"KL","state":"Kuala Lumpur","postcode":"5048"}
                """;
        mvc.perform(put("/me/addresses/new").with(customer(1)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.postcode").value("Postcode should be 5 digits"));
    }

    @Test
    void newAddressAnswers201WithLocation() throws Exception {
        AddressResponse a = new AddressResponse("0b7c", "Home", "John", "0102486720", "x", null, "KL", "KL", "50480", true, null);
        when(addresses.save(eq(1L), eq("new"), any())).thenReturn(new AddressService.Saved(a, true));
        String body = """
                {"label":"Home","fullName":"John","phone":"0102486720","line1":"x","city":"KL","state":"KL","postcode":"50480"}
                """;
        mvc.perform(put("/me/addresses/new").with(customer(1)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Location", "/me/addresses/0b7c"));
    }

    @Test
    void guestsCanSaveCookieChoices() throws Exception {
        when(account.saveCookies(any(), any(), any())).thenReturn(new CookieResponse(true, true, false, false, OffsetDateTime.now()));
        mvc.perform(put("/me/cookie-consent").header("X-Device-Id", "9b2e4f6a-1c3d-4e5f-8a7b-6c5d4e3f2a10")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"essential\":true,\"analytics\":false,\"marketing\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.saved").value(true));
    }

    @Test
    void consentsAnswerTheNewState() throws Exception {
        when(account.saveConsents(eq(1L), any())).thenReturn(new com.dailymarket.customer.dto.AccountDtos.Consents(true, false, OffsetDateTime.now()));
        mvc.perform(put("/me/consents").with(customer(1)).contentType(MediaType.APPLICATION_JSON).content("{\"marketing\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pdpa").value(true))
                .andExpect(jsonPath("$.data.marketing").value(false))
                .andExpect(jsonPath("$.data.at").exists());
    }

    @Test
    void deleteAnswers202() throws Exception {
        when(account.delete(eq(1L), any())).thenReturn(new com.dailymarket.customer.dto.AccountDtos.DeleteAccountResponse(true, 2));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/me").with(customer(1))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"bye\",\"password\":\"x\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.ordersAnonymised").value(2));
    }
}
