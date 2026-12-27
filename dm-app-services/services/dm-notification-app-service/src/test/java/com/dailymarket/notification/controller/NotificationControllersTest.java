package com.dailymarket.notification.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.notification.dto.NotificationDtos.NotificationPage;
import com.dailymarket.notification.dto.NotificationDtos.SendResult;
import com.dailymarket.notification.service.NotificationService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({NotificationController.class, InternalNotificationController.class})
@Import({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
class NotificationControllersTest {

    @Autowired MockMvc mvc;
    @MockitoBean NotificationService service;

    static JwtRequestPostProcessor customer() {
        return jwt().jwt(j -> j.subject("1").claim("roles", List.of("CUSTOMER")))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    static JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("9").claim("roles", List.of("ADMIN")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("marketing"));
    }

    static JwtRequestPostProcessor packer() {
        return jwt().jwt(j -> j.subject("8").claim("roles", List.of("ADMIN")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("orders"));
    }

    @Test
    void listNeedsLogin() throws Exception {
        mvc.perform(get("/me/notifications")).andExpect(status().isUnauthorized());
    }

    @Test
    void listReturnsUnreadInMeta() throws Exception {
        when(service.list(eq(1L), eq(true), any())).thenReturn(new NotificationPage(List.of(), new NotificationPage.Meta(1, 20, 0, 2)));
        mvc.perform(get("/me/notifications").param("unread", "true").with(customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.unread").value(2));
    }

    @Test
    void adminCannotUseCustomerEndpoints() throws Exception {
        mvc.perform(get("/me/notifications").with(admin())).andExpect(status().isForbidden());
    }

    @Test
    void markReadNeedsIdsOrAll() throws Exception {
        mvc.perform(post("/me/notifications/read").with(customer()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void markAllRead() throws Exception {
        when(service.markRead(eq(1L), any())).thenReturn(0L);
        mvc.perform(post("/me/notifications/read").with(customer()).contentType(MediaType.APPLICATION_JSON).content("{\"all\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unread").value(0));
    }

    @Test
    void savePreferences() throws Exception {
        mvc.perform(put("/me/notification-preferences").with(customer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order\":{\"email\":true,\"sms\":false,\"whatsapp\":true,\"push\":true}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.saved").value(true));
        verify(service).savePreferences(eq(1L), any());
        when(service.savePreferences(eq(1L), any())).thenReturn(java.util.Map.of("order", java.util.Map.of("email", true)));
        mvc.perform(put("/me/notification-preferences").with(customer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order\":{\"email\":true}}"))
                .andExpect(jsonPath("$.data.prefs.order.email").value(true));
    }

    @Test
    void sendIsAdminOnlyEvenUnderInternal() throws Exception {
        String body = "{\"userId\":\"usr_1\",\"type\":\"order\",\"template\":\"order.packed\",\"channels\":[\"push\"],\"data\":{\"orderId\":\"DM-888801\"}}";
        mvc.perform(post("/internal/notifications").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/notifications").with(customer()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post("/internal/notifications").with(packer()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        when(service.send(any())).thenReturn(new SendResult(true, List.of("msg_1")));
        mvc.perform(post("/internal/notifications").with(admin()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.ids[0]").value("msg_1"));
    }

    @Test
    void sendValidatesChannelAndType() throws Exception {
        mvc.perform(post("/internal/notifications").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"usr_1\",\"type\":\"spam\",\"template\":\"x\",\"channels\":[\"pigeon\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.type").exists());
    }
}
