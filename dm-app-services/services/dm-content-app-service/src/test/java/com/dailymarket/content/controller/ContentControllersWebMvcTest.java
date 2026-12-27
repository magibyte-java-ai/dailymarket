package com.dailymarket.content.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.content.dto.FaqSaveRequest;
import com.dailymarket.content.dto.FaqView;
import com.dailymarket.content.dto.ReorderRequest;
import com.dailymarket.content.service.BannerService;
import com.dailymarket.content.service.FaqService;
import com.dailymarket.content.service.PageService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = {ContentController.class, AdminContentController.class})
@ImportAutoConfiguration({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
class ContentControllersWebMvcTest {

    @Autowired MockMvc mvc;
    @MockitoBean BannerService banners;
    @MockitoBean FaqService faq;
    @MockitoBean PageService pages;

    /** A token with the role and permission codes (perms claim → authorities). */
    static RequestPostProcessor as(String role, String... perms) {
        List<GrantedAuthority> auth = new java.util.ArrayList<>();
        auth.add(new SimpleGrantedAuthority("ROLE_" + role));
        for (String p : perms) auth.add(new SimpleGrantedAuthority(p));
        return jwt().jwt(j -> j.subject("9001").claim("roles", List.of(role)).claim("perms", List.of(perms))).authorities(auth);
    }

    @Test
    void faqIsPublicCacheableAndTranslated() throws Exception {
        when(faq.list("ms")).thenReturn(List.of(new FaqView("Soalan", "Jawapan")));
        mvc.perform(get("/faq").header("Accept-Language", "ms-MY"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=60, public, stale-while-revalidate=300"))
                .andExpect(jsonPath("$.data[0].q").value("Soalan"))
                .andExpect(jsonPath("$.data[0].i18n").doesNotExist());
    }

    @Test
    void faqAllIsForStaffWithSettingsOnly() throws Exception {
        when(faq.all()).thenReturn(List.of(new FaqView("Q", "A", Map.of("zh", new FaqSaveRequest.Translation("问", "答")))));
        when(faq.list("en")).thenReturn(List.of(new FaqView("Q", "A")));
        mvc.perform(get("/faq?all=1").with(as("ADMIN", "settings")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data[0].i18n.zh.q").value("问"));
        // a guest asking for all=1 gets the normal public list
        mvc.perform(get("/faq?all=1")).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].i18n").doesNotExist());
    }

    @Test
    void adminEndpointsNeedTheRightPermission() throws Exception {
        mvc.perform(get("/admin/banners")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/admin/banners/x").with(as("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(delete("/admin/banners/x").with(as("ADMIN", "orders"))).andExpect(status().isForbidden());
        mvc.perform(delete("/admin/banners/x").with(as("ADMIN", "marketing"))).andExpect(status().isNoContent());
        mvc.perform(put("/admin/faq").with(as("ADMIN", "marketing")).contentType(MediaType.APPLICATION_JSON).content("{\"items\":[]}"))
                .andExpect(status().isForbidden());
        verify(faq, never()).save(any());
    }

    @Test
    void bannerValidation() throws Exception {
        mvc.perform(put("/admin/banners/new").with(as("ADMIN", "*")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"cta\":\"This call to action is far too long\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.title").value("Headline is required."))
                .andExpect(jsonPath("$.fields.cta").value("Up to 24 characters."));
    }

    @Test
    void reorderIsRoutedToTheLiteralPath() throws Exception {
        when(banners.reorder(any(ReorderRequest.class))).thenReturn(List.of("b", "a"));
        mvc.perform(put("/admin/banners/order").with(as("ADMIN", "*")).contentType(MediaType.APPLICATION_JSON).content("{\"order\":[\"b\",\"a\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.order[0]").value("b"));
    }

    @Test
    void faqSaveAcceptsRowsWithoutQuestion() throws Exception {
        mvc.perform(put("/admin/faq").with(as("ADMIN", "settings")).contentType(MediaType.APPLICATION_JSON).content("{\"items\":[{\"q\":\"\",\"a\":\"x\"}]}"))
                .andExpect(status().isOk());
        mvc.perform(put("/admin/faq").with(as("ADMIN", "settings")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.items").value("Send the FAQ items."));
    }
}
