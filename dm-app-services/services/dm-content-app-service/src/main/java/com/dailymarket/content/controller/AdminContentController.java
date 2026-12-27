package com.dailymarket.content.controller;

import com.dailymarket.content.dto.AdminPageView;
import com.dailymarket.content.dto.BannerInput;
import com.dailymarket.content.dto.BannerView;
import com.dailymarket.content.dto.FaqSaveRequest;
import com.dailymarket.content.dto.FaqSaveResult;
import com.dailymarket.content.dto.PageInput;
import com.dailymarket.content.dto.ReorderRequest;
import com.dailymarket.content.service.BannerService;
import com.dailymarket.content.service.FaqService;
import com.dailymarket.content.service.PageService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.PageQuery;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * admin.banners.* (staff permission "marketing"), admin.content.save and admin.faq.save ("settings"), the
 * permission keys the prototype's roles use.
 */
@RestController
@PreAuthorize(Roles.IS_ADMIN)
public class AdminContentController {

    static final String MARKETING = "marketing";
    static final String SETTINGS = "settings";
    static final String CAN_MARKETING = "hasRole('ADMIN') and (hasAuthority('marketing') or hasAuthority('*'))";
    static final String CAN_SETTINGS = "hasRole('ADMIN') and (hasAuthority('settings') or hasAuthority('*'))";

    private final BannerService banners;
    private final FaqService faq;
    private final PageService pages;

    public AdminContentController(BannerService banners, FaqService faq, PageService pages) {
        this.banners = banners;
        this.faq = faq;
        this.pages = pages;
    }

    /**
     * admin.banners.list: every banner in display order (the admin page reads the whole list). Optional
     * ?q=&status=live|scheduled|expired|inactive&page=&pageSize=&sort=sort,asc; pageSize defaults to 100.
     */
    @GetMapping("/admin/banners")
    @PreAuthorize(CAN_MARKETING)
    public ApiResponse<List<BannerView>> list(@RequestParam(required = false) String q,
                                              @RequestParam(required = false) String status,
                                              @RequestParam(required = false) Integer page,
                                              @RequestParam(required = false) Integer pageSize,
                                              @RequestParam(required = false) String sort) {
        return ApiResponse.page(banners.adminList(q, status,
                new PageQuery(page, pageSize == null ? PageQuery.MAX_PAGE_SIZE : pageSize, sort)));
    }

    /** admin.banners.reorder (literal path wins over /{id}). */
    @PutMapping("/admin/banners/order")
    @PreAuthorize(CAN_MARKETING)
    public ApiResponse<ReorderResult> reorder(@Valid @RequestBody ReorderRequest body) {
        return ApiResponse.of(new ReorderResult(banners.reorder(body)));
    }

    public record ReorderResult(List<String> order) {}

    /** admin.banners.save: id = slug, or "new" (201). */
    @PutMapping("/admin/banners/{id}")
    @PreAuthorize(CAN_MARKETING)
    public ResponseEntity<ApiResponse<BannerView>> save(@PathVariable String id, @Valid @RequestBody BannerInput body) {
        BannerView saved = banners.save(id, body);
        if ("new".equalsIgnoreCase(id)) {
            return ResponseEntity.created(URI.create("/admin/banners/" + saved.id())).body(ApiResponse.of(saved));
        }
        return ResponseEntity.ok(ApiResponse.of(saved));
    }

    @DeleteMapping("/admin/banners/{id}")
    @PreAuthorize(CAN_MARKETING)
    public ResponseEntity<Void> delete(@PathVariable String id) {
        banners.delete(id);
        return ResponseEntity.noContent().build();
    }

    /** admin.content.save: publishes new page versions; returns the page as the editor shows it. */
    @PutMapping("/admin/pages/{slug}")
    @PreAuthorize(CAN_SETTINGS)
    public ApiResponse<AdminPageView> savePage(@PathVariable String slug, @Valid @RequestBody PageInput body, CurrentUser user) {
        return ApiResponse.of(pages.save(slug, body, user));
    }

    /** admin.faq.save */
    @PutMapping("/admin/faq")
    @PreAuthorize(CAN_SETTINGS)
    public ApiResponse<FaqSaveResult> saveFaq(@Valid @RequestBody FaqSaveRequest body) {
        return ApiResponse.of(faq.save(body));
    }
}
