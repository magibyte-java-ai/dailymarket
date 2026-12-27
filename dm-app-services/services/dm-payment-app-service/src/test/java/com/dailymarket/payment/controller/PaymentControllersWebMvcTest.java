package com.dailymarket.payment.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.payment.dto.PaymentDtos.Cod;
import com.dailymarket.payment.dto.PaymentDtos.PaymentMethodsResponse;
import com.dailymarket.payment.dto.PaymentDtos.RefundRecord;
import com.dailymarket.payment.service.PaymentService;
import com.dailymarket.payment.service.RefundService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {PaymentController.class, AdminRefundController.class, InternalPaymentController.class})
@Import({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
@org.springframework.test.context.TestPropertySource(properties = {"dm.security.public-paths[0]=GET /payment-methods",
        "dm.security.public-paths[1]=POST /payments/ipay88", "dm.security.public-paths[2]=PATCH /orders/*/payment",
        "dm.security.public-paths[3]=POST /payments/ipay88/response", "dm.security.public-paths[4]=POST /payments/ipay88/backend"})
class PaymentControllersWebMvcTest {

    @Autowired MockMvc mvc;
    @MockitoBean PaymentService payments;
    @MockitoBean RefundService refunds;

    private static final String REFUND = "{\"amount\":5.00,\"to\":\"original\",\"reason\":\"Goodwill\"}";

    @Test
    void paymentMethodsArePublic() throws Exception {
        when(payments.methods(any(), any(), any())).thenReturn(new PaymentMethodsResponse(List.of("Maybank2u"), List.of(), List.of("Visa"),
                List.of(), new Cod(true, new BigDecimal("300.00"), null), "iPay88"));
        mvc.perform(get("/payment-methods"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fpxBanks[0]").value("Maybank2u"))
                .andExpect(jsonPath("$.data.cod.max").value(300.00))
                .andExpect(jsonPath("$.data.gateway").value("iPay88"));
    }

    @Test
    void refundNeedsALogin() throws Exception {
        mvc.perform(post("/admin/orders/DM-888801/refunds").contentType(MediaType.APPLICATION_JSON).content(REFUND))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void customersCantRefund() throws Exception {
        mvc.perform(post("/admin/orders/DM-888801/refunds").contentType(MediaType.APPLICATION_JSON).content(REFUND)
                        .with(jwt().jwt(j -> j.subject("1").claim("roles", List.of("CUSTOMER")))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminRefundCreates201() throws Exception {
        when(refunds.adminRefund(eq("DM-888801"), any(), any())).thenReturn(
                new RefundRecord("RF-1", new BigDecimal("5.00"), "original", "Goodwill", OffsetDateTime.now(), "completed"));
        mvc.perform(post("/admin/orders/DM-888801/refunds").contentType(MediaType.APPLICATION_JSON).content(REFUND)
                        .with(jwt().jwt(j -> j.subject("9001").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/admin/orders/DM-888801/refunds/RF-1"))
                .andExpect(jsonPath("$.data.id").value("RF-1"));
    }

    @Test
    void refundValidation() throws Exception {
        mvc.perform(post("/admin/orders/DM-888801/refunds").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":0,\"to\":\"bank\",\"reason\":\"\"}")
                        .with(jwt().jwt(j -> j.subject("9001").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.amount").exists())
                .andExpect(jsonPath("$.fields.amount").value("Enter an amount."))
                .andExpect(jsonPath("$.fields.to").exists())
                .andExpect(jsonPath("$.fields.reason").doesNotExist());   // the reason is optional
    }

    @Test
    void paymentResultValidation() throws Exception {
        mvc.perform(patch("/orders/DM-888801/payment").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"maybe\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.status").exists())
                .andExpect(jsonPath("$.fields.signature").exists());
    }

    @Test
    void startPaymentValidatesTheOrderNumber() throws Exception {
        mvc.perform(post("/payments/ipay88").contentType(MediaType.APPLICATION_JSON).content("{\"orderId\":\"123\",\"method\":\"fpx\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.orderId").exists());
    }

    @Test
    void ipay88ResponseUrlSendsTheBrowserToTheStorefront() throws Exception {
        when(payments.storefrontReturn(any())).thenReturn("https://shop/payment/return?orderId=DM-888801&status=1");
        mvc.perform(post("/payments/ipay88/response").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("RefNo", "DM-888801").param("Status", "1"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "https://shop/payment/return?orderId=DM-888801&status=1"));
    }

    @Test
    void ipay88BackendPostIsAnsweredReceiveOk() throws Exception {
        when(payments.backendPost(any())).thenReturn("RECEIVEOK");
        mvc.perform(post("/payments/ipay88/backend").contentType(MediaType.APPLICATION_FORM_URLENCODED).param("RefNo", "DM-888801"))
                .andExpect(status().isOk())
                .andExpect(content().string("RECEIVEOK"));
        when(payments.backendPost(any())).thenReturn(null);
        mvc.perform(post("/payments/ipay88/backend").contentType(MediaType.APPLICATION_FORM_URLENCODED).param("RefNo", "DM-888801"))
                .andExpect(status().isBadRequest());
    }
}