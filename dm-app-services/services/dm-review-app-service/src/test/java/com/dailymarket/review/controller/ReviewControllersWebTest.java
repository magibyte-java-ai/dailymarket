package com.dailymarket.review.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import com.dailymarket.review.dto.ReviewDtos;
import com.dailymarket.review.service.AdminReviewService;
import com.dailymarket.review.service.PhotoService;
import com.dailymarket.review.service.ReviewService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {ReviewController.class, AdminReviewController.class})
@ImportAutoConfiguration({PlatformWebConfiguration.class, PlatformSecurityConfiguration.class})
class ReviewControllersWebTest {

    @Autowired MockMvc mvc;
    @MockitoBean ReviewService reviews;
    @MockitoBean PhotoService photos;
    @MockitoBean AdminReviewService admin;

    static JwtRequestPostProcessor as(String sub, String role) {
        return jwt().jwt(j -> j.subject(sub).claim("roles", List.of(role))).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void reviewListIsPublicWithMeta() throws Exception {
        var summary = new ReviewDtos.Summary(BigDecimal.ZERO, 0, Map.of(), 0);
        when(reviews.productReviews(any(), any(), any(), any(Boolean.class), any(Integer.class), any(Integer.class), any(), any()))
                .thenReturn(new ReviewService.ProductReviewsPage(new ReviewDtos.ProductReviews(summary, List.of(), null, false, false), Page.empty()));
        mvc.perform(get("/products/wild-grouper/reviews"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("public")))
                .andExpect(jsonPath("$.data.summary.count").value(0))
                .andExpect(jsonPath("$.meta.total").value(0));
    }

    @Test
    void writingNeedsACustomerAndValidText() throws Exception {
        String body = "{\"rating\":5,\"text\":\"Very fresh fish\"}";
        mvc.perform(post("/products/wild-grouper/reviews").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/products/wild-grouper/reviews").with(as("9001", "ADMIN")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post("/products/wild-grouper/reviews").with(as("1", "CUSTOMER")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"text\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.text").value("Write at least 10 characters."));
    }

    @Test
    void moderationIsForStaffWithTheCustomersPermission() throws Exception {
        mvc.perform(get("/admin/reviews").with(as("1", "CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/reviews").with(staff("orders"))).andExpect(status().isForbidden());
        var counts = new ReviewDtos.ReviewCounts(7, 6, new BigDecimal("4.17"), 2, 1, 3, 1);
        when(admin.list(any(), any(), any(), any(), any())).thenReturn(
                new ReviewDtos.AdminReviewsPage(List.of(), new ReviewDtos.AdminReviewsMeta(1, 100, 0, counts)));
        mvc.perform(get("/admin/reviews?show=unreplied&rating=x&pageSize=100").with(staff("customers")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.page").value(1))
                .andExpect(jsonPath("$.meta.counts.all").value(7))
                .andExpect(jsonPath("$.meta.counts.average").value(4.17))
                .andExpect(jsonPath("$.meta.counts.hidden").value(1));
        mvc.perform(get("/admin/reviews").with(staff("*"))).andExpect(status().isOk());
    }

    @Test
    void replyIsLimitedTo600Characters() throws Exception {
        String text = "x".repeat(601);
        mvc.perform(put("/admin/reviews/rev_1/reply").with(staff("customers")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"" + text + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.text").value("Up to 600 characters."));
        mvc.perform(patch("/admin/reviews/rev_1").with(staff("customers")).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"pending\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.status").value("Status must be published or hidden."));
    }

    @Test
    void reviewFormMessagesMatchTheFrontend() throws Exception {
        mvc.perform(post("/products/wild-grouper/reviews").with(as("1", "CUSTOMER")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":0,\"text\":\"Very fresh fish\",\"photos\":[\"a\",\"b\",\"c\",\"d\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.rating").value("Choose a star rating."))
                .andExpect(jsonPath("$.fields.photos").value("Add up to 3 photos."));
        mvc.perform(post("/reviews/rev_1/comments").with(as("1", "CUSTOMER")).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.text").value("Write a comment first."));
    }

    @Test
    void guestsAreToldApartByDeviceThenCart() {
        org.assertj.core.api.Assertions.assertThat(ReviewController.guestId("dev-1", "cart-1")).isEqualTo("dev-1");
        org.assertj.core.api.Assertions.assertThat(ReviewController.guestId(" ", "cart-1")).isEqualTo("cart-1");
        org.assertj.core.api.Assertions.assertThat(ReviewController.guestId(null, null)).isNull();
        org.assertj.core.api.Assertions.assertThat(ReviewController.starsFilter("4")).isEqualTo(4);
        org.assertj.core.api.Assertions.assertThat(ReviewController.starsFilter("9")).isNull();
        org.assertj.core.api.Assertions.assertThat(ReviewController.starsFilter("null")).isNull();
    }

    static JwtRequestPostProcessor staff(String perm) {
        return jwt().jwt(j -> j.subject("9001").claim("roles", List.of("ADMIN")).claim("perms", List.of(perm)))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority(perm));
    }
}