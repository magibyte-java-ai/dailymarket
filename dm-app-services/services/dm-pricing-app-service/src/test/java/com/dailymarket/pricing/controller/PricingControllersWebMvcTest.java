package com.dailymarket.pricing.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import com.dailymarket.pricing.dto.AdminCouponView;
import com.dailymarket.pricing.dto.QuoteResponse;
import com.dailymarket.pricing.service.CouponService;
import com.dailymarket.pricing.service.PromotionService;
import com.dailymarket.pricing.service.QuoteService;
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

@WebMvcTest(controllers = {InternalPricingController.class, AdminCouponController.class, PromotionController.class})
@ImportAutoConfiguration({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
class PricingControllersWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    QuoteService quotes;
    @MockitoBean
    CouponService coupons;
    @MockitoBean
    PromotionService promotions;

    private static JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("9001").claim("roles", List.of("ADMIN")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static JwtRequestPostProcessor customer() {
        return jwt().jwt(j -> j.subject("1").claim("roles", List.of("CUSTOMER")))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    @Test
    void quoteIsInternalAndReturnsTotals() throws Exception {
        when(quotes.quote(any())).thenReturn(QuoteResponse.builder().subtotal(new BigDecimal("73.80"))
                .discount(new BigDecimal("7.38")).promotions(List.of()).promoTotal(BigDecimal.ZERO).shipping(new BigDecimal("8.00"))
                .sst(BigDecimal.ZERO).taxRate(new BigDecimal("0.05")).pointsAmount(BigDecimal.ZERO).walletAmount(BigDecimal.ZERO)
                .total(new BigDecimal("74.42")).couponCode("SAVE10").couponValid(true).build());
        mvc.perform(post("/internal/quotes").contentType(MediaType.APPLICATION_JSON).content("""
                        {"customerId":1,"couponCode":"SAVE10","shipping":8,"pointsUsed":0,"pointsAmount":0,"walletAmount":0,
                         "persist":false,"lines":[{"productId":1,"productSlug":"wild-grouper","categorySlug":"fish",
                         "variantId":1,"quantity":1,"unitPrice":73.80,"optionsPrice":0,"lineTotal":73.80}]}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(74.42))
                .andExpect(jsonPath("$.data.couponValid").value(true));
    }

    @Test
    void quoteWithoutLinesIsAValidationError() throws Exception {
        mvc.perform(post("/internal/quotes").contentType(MediaType.APPLICATION_JSON).content("{\"shipping\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminListNeedsAToken() throws Exception {
        mvc.perform(get("/admin/coupons")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminListRefusesCustomers() throws Exception {
        mvc.perform(get("/admin/coupons").with(customer())).andExpect(status().isForbidden());
    }

    @Test
    void adminListReturnsEveryCoupon() throws Exception {
        when(coupons.adminList(any(), any(), any())).thenReturn(List.of(AdminCouponView.builder().code("RAYA20").type("shipping")
                .state("active").custom(true).build()));
        mvc.perform(get("/admin/coupons").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").value("RAYA20"))
                .andExpect(jsonPath("$.data[0].type").value("shipping"));
    }

    @Test
    void adminNeedsTheMarketingPermission() throws Exception {
        JwtRequestPostProcessor catalogOnly = jwt().jwt(j -> j.subject("9002").claim("roles", List.of("ADMIN"))
                        .claim("perms", List.of("catalog")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        mvc.perform(get("/admin/coupons").with(catalogOnly)).andExpect(status().isForbidden());
        JwtRequestPostProcessor marketing = jwt().jwt(j -> j.subject("9003").claim("roles", List.of("ADMIN"))
                        .claim("perms", List.of("marketing")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        when(coupons.adminList(any(), any(), any())).thenReturn(List.of());
        mvc.perform(get("/admin/coupons").with(marketing)).andExpect(status().isOk());
    }

    @Test
    void creatingACouponIs201AndATakenCodeIs409() throws Exception {
        when(coupons.save(eq("RAYA20"), any(), eq(false))).thenReturn(new CouponService.Saved(
                AdminCouponView.builder().code("RAYA20").state("active").custom(true).build(), true));
        mvc.perform(put("/admin/coupons/RAYA20").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Raya","label":"RM20 off","type":"fixed","value":20,"min":100,"maxUses":1,
                                 "expiresAt":"2027-04-30","isNew":true}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("RAYA20"));
        when(coupons.save(eq("SAVE10"), any(), eq(false))).thenThrow(ApiException.conflict("CODE_TAKEN", "SAVE10 already exists."));
        mvc.perform(put("/admin/coupons/SAVE10").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"label\":\"y\",\"type\":\"percent\",\"value\":5,\"maxUses\":1,\"expiresAt\":\"2027-01-01\",\"isNew\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("CODE_TAKEN"));
    }

    @Test
    void saveReportsFormProblemsAsFields() throws Exception {
        when(coupons.save(eq("RAYA20"), any(), eq(false))).thenThrow(ApiException.validation(java.util.Map.of(
                "maxUses", "Uses per customer must be 1–99.")));
        mvc.perform(put("/admin/coupons/RAYA20").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"type\":\"bogus\",\"maxUses\":100}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.maxUses").exists());
    }

    @Test
    void deletingABuiltInCouponIsAConflict() throws Exception {
        org.mockito.Mockito.doThrow(ApiException.conflict("BUILT_IN", "Built-in demo coupons cannot be deleted."))
                .when(coupons).delete("SAVE10");
        mvc.perform(delete("/admin/coupons/SAVE10").with(admin()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("BUILT_IN"));
    }

    @Test
    void shopperPromotionsArePublic() throws Exception {
        when(coupons.listForShopper(any(), eq(null))).thenReturn(List.of());
        mvc.perform(get("/promotions")).andExpect(status().isOk()).andExpect(jsonPath("$.data").isArray());
        verify(coupons).listForShopper(any(), eq(null));
    }
}
