package com.dailymarket.loyalty.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletAdjustResponse;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletTxn;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletView;
import com.dailymarket.loyalty.service.PointsService;
import com.dailymarket.loyalty.service.ReferralService;
import com.dailymarket.loyalty.service.WalletService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.math.BigDecimal;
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

@WebMvcTest(controllers = {LoyaltyController.class, AdminWalletController.class})
@ImportAutoConfiguration({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
@TestPropertySource(properties = "spring.mvc.problemdetails.enabled=false")
class LoyaltyControllerWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    WalletService wallet;

    @MockitoBean
    PointsService points;

    @MockitoBean
    ReferralService referrals;

    static JwtRequestPostProcessor customer() {
        return jwt().jwt(j -> j.subject("1").claim("roles", List.of("CUSTOMER"))).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    static JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("3").claim("roles", List.of("ADMIN"))).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    @Test
    void walletNeedsLogin() throws Exception {
        mvc.perform(get("/me/wallet")).andExpect(status().isUnauthorized());
    }

    @Test
    void walletOfTheCaller() throws Exception {
        when(wallet.get(1L)).thenReturn(new WalletView(new BigDecimal("30.00"), "MYR", false, List.of()));
        mvc.perform(get("/me/wallet").with(customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.balance").value(30.00));
    }

    @Test
    void staffCantUseShopperWallet() throws Exception {
        mvc.perform(get("/me/wallet").with(admin())).andExpect(status().isForbidden());
    }

    @Test
    void redeemValidatesTheCode() throws Exception {
        mvc.perform(post("/me/referral/redeem").with(customer()).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.code").exists());
        verifyNoInteractions(referrals);
    }

    @Test
    void customersCantAdjustWallets() throws Exception {
        mvc.perform(post("/admin/customers/usr_1/wallet").with(customer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"note\":\"x\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(wallet);
    }

    @Test
    void adminAdjustAnswers201() throws Exception {
        when(wallet.adjust(eq("usr_1"), any(), any(), eq("k1"))).thenReturn(new WalletAdjustResponse(new BigDecimal("40.00"),
                new WalletTxn("t1", "credit", new BigDecimal("10.00"), "Late", OffsetDateTime.now()), true));
        mvc.perform(post("/admin/customers/usr_1/wallet").with(admin()).header("Idempotency-Key", "k1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"10.00\",\"note\":\"Late\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.balance").value(40.00))
                .andExpect(jsonPath("$.data.notified").value(true));
    }

    @Test
    void adminAdjustRejectsMissingAmount() throws Exception {
        mvc.perform(post("/admin/customers/usr_1/wallet").with(admin()).contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.amount").value("Enter an amount"));
    }
}
