package com.dailymarket.catalog.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dailymarket.catalog.dto.PageResult;
import com.dailymarket.catalog.dto.ProductSummary;
import com.dailymarket.catalog.service.CategoryService;
import com.dailymarket.catalog.service.ProductAdminService;
import com.dailymarket.catalog.service.ProductEditorService;
import com.dailymarket.catalog.service.ProductImportService;
import com.dailymarket.catalog.service.StorefrontService;
import com.dailymarket.platform.config.PlatformWebConfiguration;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(controllers = {CatalogController.class, AdminProductController.class})
@ImportAutoConfiguration({PlatformSecurityConfiguration.class, PlatformWebConfiguration.class})
class CatalogControllersWebMvcTest {

    @Autowired MockMvc mvc;
    @MockitoBean StorefrontService storefront;
    @MockitoBean CategoryService categories;
    @MockitoBean ProductAdminService admin;
    @MockitoBean ProductEditorService editor;
    @MockitoBean ProductImportService importer;
    @MockitoBean com.dailymarket.catalog.service.AdminProductQueryService query;

    static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("9001").claim("roles", List.of("ADMIN")).claim("perms", List.of("catalog")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("catalog"));
    }

    static RequestPostProcessor customer() {
        return jwt().jwt(j -> j.subject("1").claim("roles", List.of("CUSTOMER"))).authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    @Test
    void publicListIsCacheableAndPaged() throws Exception {
        ProductSummary s = ProductSummary.builder().id("wild-grouper").name("Wild Grouper").price(new BigDecimal("39.00")).build();
        when(storefront.products(any(), eq(1), eq(20), eq("zh"))).thenReturn(new PageResult<>(List.of(s), 1, 20, 1));
        mvc.perform(get("/products").header("Accept-Language", "zh-CN"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=60, public, stale-while-revalidate=300"))
                .andExpect(jsonPath("$.data[0].id").value("wild-grouper"))
                .andExpect(jsonPath("$.meta.total").value(1));
    }

    @Test
    void unknownProductIs404Problem() throws Exception {
        when(storefront.product("nope", "en")).thenThrow(ApiException.notFound("Product", "nope"));
        mvc.perform(get("/products/nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void pageSizeIsLimited() throws Exception {
        mvc.perform(get("/products").param("pageSize", "500")).andExpect(status().isBadRequest());
    }

    @Test
    void adminListNeedsAToken() throws Exception {
        mvc.perform(get("/admin/products")).andExpect(status().isUnauthorized());
    }

    @Test
    void customersCannotUseAdminEndpoints() throws Exception {
        mvc.perform(delete("/admin/products/x").with(customer())).andExpect(status().isForbidden());
    }

    @Test
    void adminDeleteReturns204() throws Exception {
        mvc.perform(delete("/admin/products/test-fish").with(admin())).andExpect(status().isNoContent());
    }

    @Test
    void staffWithoutTheCatalogPermissionAreRefused() throws Exception {
        mvc.perform(delete("/admin/products/x").with(jwt().jwt(j -> j.subject("9002").claim("roles", List.of("ADMIN")).claim("perms", List.of("orders")))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("orders")))).andExpect(status().isForbidden());
    }

    @Test
    void listIdsAndExcludeAreParsed() throws Exception {
        when(storefront.products(any(), eq(1), eq(20), eq("en"))).thenReturn(new PageResult<>(List.of(), 1, 20, 0));
        mvc.perform(get("/products").param("ids", "a,b").param("ids", "c").param("exclude", "x").param("category", "deals"))
                .andExpect(status().isOk());
        org.mockito.Mockito.verify(storefront).products(org.mockito.ArgumentMatchers.argThat(f ->
                f.ids().equals(List.of("a", "b", "c")) && "x".equals(f.exclude()) && "deals".equals(f.category())), eq(1), eq(20), eq("en"));
    }

    @Test
    void emptySearchFindsNothing() throws Exception {
        mvc.perform(get("/search").param("q", " ")).andExpect(status().isOk()).andExpect(jsonPath("$.meta.total").value(0));
    }

    @Test
    void detailListGoesToTheEditorQuery() throws Exception {
        when(query.details(eq(List.of("wild-grouper")), any())).thenReturn(new com.dailymarket.catalog.dto.AdminProductsPage<>(List.of(),
                new com.dailymarket.catalog.dto.AdminProductsPage.Meta(1, 20, 0, null, null, null, null)));
        mvc.perform(get("/admin/products").with(admin()).param("ids", "wild-grouper").param("detail", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.meta.total").value(0));
    }
}