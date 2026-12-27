package com.dailymarket.audit.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.audit.dto.AuditEntryView;
import com.dailymarket.audit.mapper.AuditMapper;
import com.dailymarket.audit.service.AuditService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminAuditController.class)
@Import({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
class AdminAuditControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean AuditService audit;
    @MockitoBean AuditMapper mapper;

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/admin/audit-log")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void customerIs403() throws Exception {
        mvc.perform(get("/admin/audit-log").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminGetsPagedList() throws Exception {
        when(audit.search(any(), any())).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));
        when(mapper.toView(any())).thenReturn(AuditEntryView.builder().id("au_1").at(OffsetDateTime.now()).build());
        mvc.perform(get("/admin/audit-log").param("page", "1").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("settings"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.page").value(1))
                .andExpect(jsonPath("$.meta.total").value(0));
    }

    @Test
    void adminWithoutSettingsPermissionIs403() throws Exception {
        mvc.perform(get("/admin/audit-log").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("orders"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void tooLongSearchIs400() throws Exception {
        mvc.perform(get("/admin/audit-log").param("q", "x".repeat(300))
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("*"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
}
