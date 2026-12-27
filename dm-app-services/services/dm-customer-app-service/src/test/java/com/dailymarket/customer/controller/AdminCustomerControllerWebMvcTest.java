package com.dailymarket.customer.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.customer.dto.AdminCustomerDtos.CustomerRow;
import com.dailymarket.customer.dto.AdminCustomerDtos.UpdateResponse;
import com.dailymarket.customer.service.AdminCustomerService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AdminCustomerController.class)
@ImportAutoConfiguration({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
@TestPropertySource(properties = "spring.mvc.problemdetails.enabled=false")
class AdminCustomerControllerWebMvcTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AdminCustomerService customers;

    @Test
    void customersCantOpenTheAdminList() throws Exception {
        mvc.perform(get("/admin/customers").with(AccountControllerWebMvcTest.customer(1)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(customers);
    }

    @Test
    void anonymousGets401() throws Exception {
        mvc.perform(get("/admin/customers")).andExpect(status().isUnauthorized());
    }

    @Test
    void listIsPaged() throws Exception {
        CustomerRow row = CustomerRow.builder().id("usr_1").name("John Daily").status("active").build();
        when(customers.list(any(), any())).thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));
        mvc.perform(get("/admin/customers").param("q", "john").with(AccountControllerWebMvcTest.admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("usr_1"))
                .andExpect(jsonPath("$.meta.total").value(1))
                .andExpect(jsonPath("$.meta.page").value(1));
    }

    @Test
    void blockReturnsTheNewStatus() throws Exception {
        when(customers.update(eq("usr_4"), any())).thenReturn(new UpdateResponse("usr_4", true, "blocked"));
        mvc.perform(patch("/admin/customers/usr_4").with(AccountControllerWebMvcTest.admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"blocked\":true,\"reason\":\"COD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.blocked").value(true));
    }

    @Test
    void emptyNoteIsRejected() throws Exception {
        mvc.perform(post("/admin/customers/usr_1/notes").with(AccountControllerWebMvcTest.admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.text").value("Write a note first."));
        verifyNoInteractions(customers);
    }
}
