package com.dailymarket.identity.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.identity.dto.AdminDtos.RolesView;
import com.dailymarket.identity.dto.AuthDtos.Session;
import com.dailymarket.identity.dto.AuthDtos.UserView;
import com.dailymarket.identity.exception.IdentityExceptions;
import com.dailymarket.identity.exception.IdentityExceptions.GoneException;
import com.dailymarket.identity.mapper.StaffMapper;
import com.dailymarket.identity.service.AuthService;
import com.dailymarket.identity.service.RoleService;
import com.dailymarket.identity.service.StaffService;
import com.dailymarket.identity.service.UserAccountService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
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

@WebMvcTest({AuthController.class, AdminStaffController.class, InternalUserController.class})
@Import({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
class IdentityControllersTest {

    @Autowired MockMvc mvc;
    @MockitoBean AuthService auth;
    @MockitoBean StaffService staff;
    @MockitoBean RoleService roles;
    @MockitoBean StaffMapper mapper;
    @MockitoBean UserAccountService accounts;

    @Test
    void loginIsPublicAndReturnsSession() throws Exception {
        when(auth.login(any(), any(), any())).thenReturn(new Session(UserView.builder().id("u1").email("a@b.co").build(), "jwt",
                OffsetDateTime.now(), "rt", OffsetDateTime.now(), true, false));
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@b.co\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").value("jwt"))
                .andExpect(jsonPath("$.data.admin").value(true))
                .andExpect(jsonPath("$.data.isNewUser").value(false))
                .andExpect(jsonPath("$.data.user.id").value("u1"));
    }

    @Test
    void loginValidatesEmail() throws Exception {
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"nope\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.email").exists());
    }

    @Test
    void wrongPasswordIs401() throws Exception {
        when(auth.login(any(), any(), any())).thenThrow(IdentityExceptions.invalidCredentials());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@b.co\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.reason").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.fields.password").value("Enter a valid password"));
    }

    @Test
    void expiredOtpIs410WithCodeField() throws Exception {
        when(auth.verifyOtp(any(), any(), any())).thenThrow(IdentityExceptions.otpExpired());
        mvc.perform(post("/auth/otp/verify").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"0102486720\",\"code\":\"1234\"}"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.reason").value("OTP_EXPIRED"))
                .andExpect(jsonPath("$.fields.code").exists());
    }

    @Test
    void expiredResetLinkIs410() throws Exception {
        org.mockito.Mockito.doThrow(new GoneException("TOKEN_EXPIRED", "This reset link has expired")).when(auth).setPassword(any(), any());
        mvc.perform(post("/auth/password").contentType(MediaType.APPLICATION_JSON).content("{\"resetToken\":\"t\",\"password\":\"longenough\"}"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.reason").value("TOKEN_EXPIRED"));
    }

    @Test
    void shortPasswordIs400() throws Exception {
        mvc.perform(post("/auth/password").contentType(MediaType.APPLICATION_JSON).content("{\"resetToken\":\"t\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void passwordResetIs202() throws Exception {
        mvc.perform(post("/auth/password/reset").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@b.co\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.sent").value(true));
    }

    @Test
    void logoutIsPublicAndRevokesByRefreshToken() throws Exception {
        mvc.perform(post("/auth/logout").contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"rt\"}"))
                .andExpect(status().isNoContent());
        verify(auth).logout(any(), eq("rt"));
        mvc.perform(post("/auth/logout").with(jwt().jwt(j -> j.subject("1").claim("roles", List.of("CUSTOMER")))
                        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void adminEndpointsNeedAdmin() throws Exception {
        mvc.perform(get("/admin/roles")).andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/roles").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
        when(roles.list()).thenReturn(new RolesView(List.of(), List.of()));
        // like the web app: Settings > Staff & roles needs the "settings" permission
        mvc.perform(get("/admin/roles").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("orders"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/roles").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("settings"))))
                .andExpect(status().isOk());
    }

    @Test
    void changingRolesNeedsSettingsPermission() throws Exception {
        String body = "{\"label\":\"Packer\",\"permissions\":[\"orders\"]}";
        mvc.perform(put("/admin/roles/packer").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"),
                        new SimpleGrantedAuthority("orders"))).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/admin/roles/packer").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"),
                        new SimpleGrantedAuthority("settings"))))
                .andExpect(status().isNoContent());
        verify(roles).delete("packer");
    }

    @Test
    void staffSaveValidatesBody() throws Exception {
        mvc.perform(put("/admin/staff/new").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("*")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\",\"email\":\"bad\",\"role\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.email").exists());
    }

    @Test
    void internalUserEndpoints() throws Exception {
        when(accounts.lookup(any())).thenReturn(List.of(new com.dailymarket.identity.dto.AdminDtos.InternalUserView(
                1L, "john@example.com", "+60102486720", true, null)));
        mvc.perform(post("/internal/users/lookup").contentType(MediaType.APPLICATION_JSON).content("{\"ids\":[1]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].userId").value(1))
                .andExpect(jsonPath("$.data[0].hasPassword").value(true));
        mvc.perform(post("/internal/users/1/password/verify").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"x\"}"))
                .andExpect(status().isNoContent());
        org.mockito.Mockito.doThrow(new com.dailymarket.platform.error.ApiException(com.dailymarket.platform.error.ErrorCode.FORBIDDEN,
                        "WRONG_PASSWORD", "Your password is incorrect", java.util.Map.of("password", "Your password is incorrect")))
                .when(accounts).verifyPassword(eq(2L), any());
        mvc.perform(post("/internal/users/2/password/verify").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"x\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.reason").value("WRONG_PASSWORD"))
                .andExpect(jsonPath("$.fields.password").exists());
        mvc.perform(patch("/internal/users/1/credentials").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.password").exists());
    }

    @Test
    void internalStatusIs204AndValidated() throws Exception {
        mvc.perform(patch("/internal/users/1/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"blocked\"}"))
                .andExpect(status().isNoContent());
        verify(accounts).setStatus(eq(1L), eq("blocked"));
        mvc.perform(patch("/internal/users/1/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"deleted\"}"))
                .andExpect(status().isBadRequest());
    }
}
