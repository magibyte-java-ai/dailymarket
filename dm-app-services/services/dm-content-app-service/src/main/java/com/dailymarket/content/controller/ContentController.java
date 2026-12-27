package com.dailymarket.content.controller;

import com.dailymarket.content.config.Lang;
import com.dailymarket.content.dto.BannerView;
import com.dailymarket.content.dto.FaqView;
import com.dailymarket.content.service.BannerService;
import com.dailymarket.content.service.FaqService;
import com.dailymarket.content.service.PageService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import java.time.Duration;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public content (cacheable, ETags): catalog.banners, content.faq, content.page.
 * {@code ?all=1} on /faq and /pages/:slug is the admin editor's view (translations and history); it needs a staff
 * token with the settings permission and is never cached. Without one, {@code all} is ignored.
 */
@RestController
public class ContentController {

    static final CacheControl CACHE = CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic().staleWhileRevalidate(Duration.ofSeconds(300));

    private final BannerService banners;
    private final FaqService faq;
    private final PageService pages;

    public ContentController(BannerService banners, FaqService faq, PageService pages) {
        this.banners = banners;
        this.faq = faq;
        this.pages = pages;
    }

    @GetMapping("/banners")
    public ResponseEntity<ApiResponse<List<BannerView>>> banners(@RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String al) {
        return cached(ApiResponse.of(banners.live(Lang.resolve(al))));
    }

    @GetMapping("/faq")
    public ResponseEntity<ApiResponse<List<FaqView>>> faq(@RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String al,
                                                         @RequestParam(required = false) String all, CurrentUser user) {
        if (wantsAll(all, user)) return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(faq.all()));
        return cached(ApiResponse.of(faq.list(Lang.resolve(al))));
    }

    @GetMapping("/pages/{slug}")
    public ResponseEntity<? extends ApiResponse<?>> page(@PathVariable String slug,
                                                        @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String al,
                                                        @RequestParam(required = false) String all, CurrentUser user) {
        if (wantsAll(all, user)) return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(pages.admin(slug)));
        return cached(ApiResponse.of(pages.get(slug, Lang.resolve(al))));
    }

    static boolean wantsAll(String all, CurrentUser user) {
        boolean asked = all != null && !all.isBlank() && !"0".equals(all) && !"false".equalsIgnoreCase(all);
        return asked && user != null && user.can(AdminContentController.SETTINGS);
    }

    private static <T> ResponseEntity<T> cached(T body) {
        return ResponseEntity.ok().cacheControl(CACHE).header(HttpHeaders.VARY, HttpHeaders.ACCEPT_LANGUAGE).body(body);
    }
}
