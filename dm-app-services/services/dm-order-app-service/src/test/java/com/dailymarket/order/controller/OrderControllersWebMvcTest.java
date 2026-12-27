package com.dailymarket.order.controller;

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

import com.dailymarket.order.dto.AdminDtos.StatusResponse;
import com.dailymarket.order.dto.CheckoutDtos.PaymentNext;
import com.dailymarket.order.dto.CheckoutDtos.PlaceOrderResponse;
import com.dailymarket.order.dto.OrderDtos.CustomerOrderStats;
import com.dailymarket.order.service.OrderService.MinePage;
import java.math.BigDecimal;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.service.AdminOrderService;
import com.dailymarket.order.service.CheckoutService;
import com.dailymarket.order.service.OrderService;
import com.dailymarket.order.service.ReportService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = {CheckoutController.class, OrderController.class, AdminOrderController.class,
        AdminReportController.class, InternalOrderController.class, InternalCustomerOrdersController.class})
@Import({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
@TestPropertySource(properties = {"dm.security.public-paths[0]=POST /checkout/validate", "dm.security.public-paths[1]=POST /orders"})
class OrderControllersWebMvcTest {

    @Autowired MockMvc mvc;
    @MockitoBean CheckoutService checkout;
    @MockitoBean OrderService orders;
    @MockitoBean AdminOrderService admin;
    @MockitoBean ReportService reports;

    private static RequestPostProcessor customer() {
        return jwt().jwt(j -> j.subject("1").claim("roles", List.of("CUSTOMER"))).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private static RequestPostProcessor staff() {
        return jwt().jwt(j -> j.subject("9001").claim("roles", List.of("ADMIN"))).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static final String ORDER = """
            {"fulfilment":{"type":"delivery","method":"standard","address":{"fullName":"John","phone":"0102486720","line1":"D10","city":"KL","postcode":"50480"}},
             "contact":{"fullName":"John Daily","email":"john@example.com","phone":"0102486720"},
             "payment":{"type":"fpx","bank":"Maybank2u"},"consent":{"pdpa":true}}""";

    @Test
    void guestsMayPlaceOrders201() throws Exception {
        when(checkout.place(any(), any(), eq("cart_7f3a"), any()))
                .thenReturn(new PlaceOrderResponse(OrderView.builder().id("DM-12345678").build(), "pay", new PaymentNext("redirect")));
        mvc.perform(post("/orders").header("X-Cart-Id", "cart_7f3a").contentType(MediaType.APPLICATION_JSON).content(ORDER))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/orders/DM-12345678"))
                .andExpect(jsonPath("$.data.order.id").value("DM-12345678"))
                .andExpect(jsonPath("$.data.next").value("pay"))
                .andExpect(jsonPath("$.data.payment.next").value("redirect"));
    }

    @Test
    void dependencyDownIs503() throws Exception {
        when(checkout.place(any(), any(), any(), any())).thenThrow(ApiException.unavailable("Pricing"));
        mvc.perform(post("/orders").header("X-Cart-Id", "c").contentType(MediaType.APPLICATION_JSON).content(ORDER))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.reason").value("DEPENDENCY_UNAVAILABLE"));
    }

    @Test
    void myOrdersNeedALogin() throws Exception {
        mvc.perform(get("/me/orders")).andExpect(status().isUnauthorized());
        mvc.perform(get("/orders/DM-888801")).andExpect(status().isUnauthorized());
    }

    @Test
    void someoneElsesOrderIs404() throws Exception {
        when(orders.get(any(), eq("DM-888803"))).thenThrow(ApiException.notFound("order", "DM-888803"));
        mvc.perform(get("/orders/DM-888803").with(customer())).andExpect(status().isNotFound());
    }

    @Test
    void customersCantUseAdminEndpoints() throws Exception {
        mvc.perform(get("/admin/orders").with(customer())).andExpect(status().isForbidden());
        mvc.perform(patch("/admin/orders/DM-888801/status").with(customer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"packed\"}")).andExpect(status().isForbidden());
    }

    @Test
    void adminStatusChange() throws Exception {
        when(admin.updateStatus(eq("DM-888803"), any(), any()))
                .thenReturn(new StatusResponse("DM-888803", "delivered", "Delivered", null, List.of()));
        mvc.perform(patch("/admin/orders/DM-888803/status").with(staff()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"delivered\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("delivered"));
        mvc.perform(patch("/admin/orders/DM-888803/status").with(staff()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"flying\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.status").exists());
    }

    @Test
    void badTransitionIs409() throws Exception {
        when(admin.updateStatus(any(), any(), any())).thenThrow(ApiException.conflict("BAD_TRANSITION", "no"));
        mvc.perform(patch("/admin/orders/DM-888801/status").with(staff()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"packed\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("BAD_TRANSITION"));
    }

    @Test
    void cancelNeedsAReason() throws Exception {
        mvc.perform(post("/orders/DM-888801/cancel").with(customer()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.reason").exists());
    }

    private static RequestPostProcessor staffWith(String... perms) {
        return jwt().jwt(j -> j.subject("9002").claim("roles", List.of("ADMIN")).claim("perms", List.of(perms)))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    @Test
    void adminOrdersNeedTheOrdersPermission() throws Exception {
        mvc.perform(get("/admin/orders").with(staffWith("catalog"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/reports/sales").with(staffWith("orders"))).andExpect(status().isForbidden());
    }

    @Test
    void myOrdersCarryTheTabCounters() throws Exception {
        when(orders.mine(any(), any(), any())).thenReturn(new MinePage(new PageImpl<>(List.of(), PageRequest.of(0, 10), 0),
                Map.of("all", 3L, "unpaid", 1L)));
        mvc.perform(get("/me/orders").with(customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.page").value(1))
                .andExpect(jsonPath("$.meta.counts.all").value(3))
                .andExpect(jsonPath("$.meta.counts.unpaid").value(1));
    }

    @Test
    void csvExportFileNameAndBom() throws Exception {
        when(reports.export(eq("orders"), eq(7))).thenReturn("order_id\n");
        mvc.perform(get("/admin/reports/orders/export?days=7").with(staff()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"dailymarket-orders-last-7-days.csv\""))
                .andExpect(content().bytes("\uFEFForder_id\n".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        mvc.perform(get("/admin/reports/sales?days=999").with(staff()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.days").value("Choose 1 to 366 days"));
    }

    @Test
    void internalCustomerOrderStats() throws Exception {
        when(orders.customerStats(List.of(1L, 2L))).thenReturn(List.of(
                new CustomerOrderStats(1L, 3, new BigDecimal("120.50"), null), new CustomerOrderStats(2L, 0, new BigDecimal("0.00"), null)));
        mvc.perform(post("/internal/customers/order-stats").contentType(MediaType.APPLICATION_JSON).content("{\"customerIds\":[1,2]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].orders").value(3))
                .andExpect(jsonPath("$.data[0].spent").value(120.5))
                .andExpect(jsonPath("$.data[1].orders").value(0));
        when(orders.customerOrders(1L, 50)).thenReturn(List.of());
        mvc.perform(get("/internal/customers/1/orders")).andExpect(status().isOk()).andExpect(jsonPath("$.data").isArray());
    }
}