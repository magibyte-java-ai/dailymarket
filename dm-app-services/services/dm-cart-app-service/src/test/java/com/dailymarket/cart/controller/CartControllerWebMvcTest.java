package com.dailymarket.cart.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.cart.dto.CartDtos.Cart;
import com.dailymarket.cart.service.CartService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {CartController.class, InternalCartController.class})
@ImportAutoConfiguration({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
class CartControllerWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    CartService carts;

    private static Cart empty(String id) {
        return Cart.builder().id(id).lines(List.of()).substitutionDefault("similar").build();
    }

    @Test
    void guestsGetACartIdBack() throws Exception {
        when(carts.resolve(any(), isNull())).thenReturn("g-0123456789abcdef0123");
        when(carts.get(eq("g-0123456789abcdef0123"), any(CartService.View.class))).thenReturn(empty("g-0123456789abcdef0123"));
        mvc.perform(get("/cart"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cart-Id", "g-0123456789abcdef0123"))
                .andExpect(jsonPath("$.data.id").value("g-0123456789abcdef0123"));
    }

    @Test
    void postcodeAndMethodPriceTheCart() throws Exception {
        when(carts.resolve(any(), eq("g-0123456789abcdef0123"))).thenReturn("g-0123456789abcdef0123");
        when(carts.get(eq("g-0123456789abcdef0123"), eq(new CartService.View("50450", "standard"))))
                .thenReturn(empty("g-0123456789abcdef0123"));
        mvc.perform(get("/cart").header("X-Cart-Id", "g-0123456789abcdef0123").param("postcode", "50450").param("method", "standard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("g-0123456789abcdef0123"))
                .andExpect(jsonPath("$.data.totals").value(org.hamcrest.Matchers.nullValue()));
        org.mockito.Mockito.verify(carts).get("g-0123456789abcdef0123", new CartService.View("50450", "standard"));
    }

    @Test
    void addItemReturns201AndValidates() throws Exception {
        when(carts.resolve(any(), eq("g-0123456789abcdef0123"))).thenReturn("g-0123456789abcdef0123");
        when(carts.addItem(eq("g-0123456789abcdef0123"), isNull(), any(), any(CartService.View.class))).thenReturn(empty("g-0123456789abcdef0123"));
        mvc.perform(post("/cart/items").header("X-Cart-Id", "g-0123456789abcdef0123").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"wild-grouper\",\"variantId\":\"500g\",\"qty\":2,\"cut\":\"Fillet\",\"addons\":[\"Vacuum Pack\"]}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/cart/items").contentType(MediaType.APPLICATION_JSON).content("{\"productId\":\"wild-grouper\",\"qty\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void outOfStockIs422() throws Exception {
        when(carts.resolve(any(), any())).thenReturn("g-0123456789abcdef0123");
        when(carts.addItem(any(), any(), any(), any(CartService.View.class))).thenThrow(ApiException.businessRule("OUT_OF_STOCK", "Sorry, out of stock."));
        mvc.perform(post("/cart/items").contentType(MediaType.APPLICATION_JSON).content("{\"productId\":\"sea-bass\",\"qty\":1}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.reason").value("OUT_OF_STOCK"));
    }

    @Test
    void rewardsAreForCustomersOnly() throws Exception {
        mvc.perform(patch("/cart/rewards").contentType(MediaType.APPLICATION_JSON).content("{\"usePoints\":true}"))
                .andExpect(status().isUnauthorized());   // anonymous → 401
        when(carts.resolve(any(), any())).thenReturn("c-1");
        mvc.perform(patch("/cart/rewards").with(jwt().jwt(j -> j.subject("1").claim("roles", List.of("CUSTOMER")))
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"usePoints\":true}"))
                .andExpect(status().isOk());
    }

    @Test
    void substitutionValuesAreChecked() throws Exception {
        mvc.perform(patch("/cart/items/k/substitution").contentType(MediaType.APPLICATION_JSON).content("{\"substitution\":\"maybe\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void internalCartIsOpen() throws Exception {
        when(carts.internal("c-1")).thenThrow(ApiException.notFound("cart", "c-1"));
        mvc.perform(get("/internal/carts/c-1")).andExpect(status().isNotFound());
    }
}
