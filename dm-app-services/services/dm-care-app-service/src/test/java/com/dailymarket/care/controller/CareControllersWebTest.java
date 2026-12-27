package com.dailymarket.care.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.care.dto.CareDtos.ClaimPage;
import com.dailymarket.care.dto.CareDtos.ContactResult;
import com.dailymarket.care.exception.FileTooLargeException;
import java.util.Map;
import com.dailymarket.care.service.AdminClaimService;
import com.dailymarket.care.service.ClaimService;
import com.dailymarket.care.service.ContactService;
import com.dailymarket.care.service.PhotoService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {CareController.class, AdminClaimController.class})
@ImportAutoConfiguration({PlatformWebConfiguration.class, PlatformSecurityConfiguration.class})
class CareControllersWebTest {

    @Autowired MockMvc mvc;
    @MockitoBean ContactService contact;
    @MockitoBean ClaimService claims;
    @MockitoBean PhotoService photos;
    @MockitoBean AdminClaimService admin;

    static JwtRequestPostProcessor as(String sub, String role) {
        return jwt().jwt(j -> j.subject(sub).claim("roles", List.of(role))).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    static JwtRequestPostProcessor staff(String perm) {
        return jwt().jwt(j -> j.subject("9001").claim("roles", List.of("ADMIN")).claim("perms", List.of(perm)))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority(perm));
    }

    @Test
    void contactIsPublicAndAccepted() throws Exception {
        when(contact.send(any(), any())).thenReturn(new ContactResult("CS-20261123-0042"));
        mvc.perform(post("/contact").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Aina\",\"email\":\"aina@example.com\",\"message\":\"Do you deliver on Sunday?\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.ticketId").value("CS-20261123-0042"));
        mvc.perform(post("/contact").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Aina\",\"email\":\"x\",\"message\":\"hi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.email").value("Enter a valid email address"))
                .andExpect(jsonPath("$.fields.message").value("Write at least 10 characters."));
    }

    @Test
    void claimsNeedACustomerAndValidItems() throws Exception {
        String body = "{\"items\":[{\"index\":0,\"qty\":1,\"reason\":\"Damaged\"}],\"resolution\":\"wallet\"}";
        mvc.perform(post("/orders/DM-888801/claims").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(get("/me/claims").with(as("9001", "ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(post("/orders/DM-888801/claims").with(as("1", "CUSTOMER")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[],\"resolution\":\"cash\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.items").exists())
                .andExpect(jsonPath("$.fields.resolution").exists());
    }

    @Test
    void resolvingIsForStaff() throws Exception {
        String body = "{\"decision\":\"approved\",\"amount\":5,\"to\":\"wallet\"}";
        mvc.perform(patch("/admin/claims/CLM-466124").with(as("1", "CUSTOMER")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/admin/claims/CLM-466124").with(staff("catalog")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/admin/claims/CLM-466124").with(staff("orders")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"maybe\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.decision").exists());
    }

    @Test
    void adminListCarriesTabCounts() throws Exception {
        when(admin.list(any(), any(), any(), any(), any())).thenReturn(new ClaimPage(List.of(),
                new ClaimPage.Meta(1, 20, 0, Map.of("open", 0L, "approved", 1L, "rejected", 0L, "all", 1L))));
        mvc.perform(get("/admin/claims").param("status", "open").with(staff("*")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.meta.page").value(1))
                .andExpect(jsonPath("$.meta.pageSize").value(20))
                .andExpect(jsonPath("$.meta.counts.approved").value(1))
                .andExpect(jsonPath("$.meta.counts.all").value(1));
    }

    @Test
    void tooLargePhotoIs413() throws Exception {
        when(photos.upload(eq("claims"), any())).thenThrow(new FileTooLargeException());
        mvc.perform(multipart("/claims/photos").file(new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1})).with(as("1", "CUSTOMER")))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.reason").value("FILE_TOO_LARGE"))
                .andExpect(jsonPath("$.fields.file").value("Photos can be up to 5 MB"));
    }
}