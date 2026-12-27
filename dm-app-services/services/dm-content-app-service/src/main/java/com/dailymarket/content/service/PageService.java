package com.dailymarket.content.service;

import com.dailymarket.content.config.Lang;
import com.dailymarket.content.domain.CurrentPage;
import com.dailymarket.content.domain.Page;
import com.dailymarket.content.domain.PageVersion;
import com.dailymarket.content.dto.AdminPageView;
import com.dailymarket.content.dto.PageInput;
import com.dailymarket.content.dto.PageView;
import com.dailymarket.content.repository.CurrentPageRepository;
import com.dailymarket.content.repository.PageRepository;
import com.dailymarket.content.repository.PageVersionRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Policy and company pages: the current version per language (English fallback) for the shop, the admin view
 * (translations + history) and versioned publishing. Every published version is kept (PDPA).
 */
@Service
public class PageService {

    /** Old and new names of the same page (the prototype's "returns" page is "refunds" in older data). */
    static final Map<String, List<String>> ALIASES = Map.of(
            "returns", List.of("refunds"),
            "refunds", List.of("returns"),
            "returns-refunds", List.of("returns", "refunds"));
    static final int HISTORY = 10;

    private final PageRepository pages;
    private final PageVersionRepository versions;
    private final CurrentPageRepository current;
    private final AdminAudit audit;

    public PageService(PageRepository pages, PageVersionRepository versions, CurrentPageRepository current, AdminAudit audit) {
        this.pages = pages;
        this.versions = versions;
        this.current = current;
        this.audit = audit;
    }

    /** content.page for shoppers, in their language (English when there is no translation). */
    @Transactional(readOnly = true)
    public PageView get(String slug, String lang) {
        for (String s : candidates(slug)) {
            Optional<CurrentPage> p = current.findBySlugAndLanguageCode(s, lang).or(() -> current.findBySlugAndLanguageCode(s, Lang.DEFAULT));
            if (p.isPresent()) {
                CurrentPage c = p.get();
                return new PageView(normalize(slug), c.getTitle(), c.getBody(), c.getVersionNumber(), c.getLanguageCode(), c.getUpdatedAt());
            }
        }
        throw ApiException.notFound("Page", slug);
    }

    /** content.page?all=1 for the admin editor: English text, translations and history. */
    @Transactional(readOnly = true)
    public AdminPageView admin(String slug) {
        Page page = find(slug).orElseThrow(() -> ApiException.notFound("Page", slug));
        return adminView(page, normalize(slug));
    }

    /** admin.content.save: creates the page if needed and publishes new current versions (older ones are kept). */
    @Transactional
    public AdminPageView save(String slug, PageInput in, CurrentUser user) {
        String s = normalize(slug);
        if (!s.matches("^[a-z0-9-]{2,40}$")) throw ApiException.validation("slug", "Use 2–40 lowercase letters, numbers or dashes.");
        Page page = find(s).orElseGet(() -> {
            Page p = new Page();
            p.setSlug(s);
            return pages.saveAndFlush(p);
        });
        String only = in.language();
        if (only == null || Lang.DEFAULT.equals(only)) {
            publish(page, Lang.DEFAULT, in.title(), in.body(), user);
        } else {
            publish(page, only, in.title(), in.body(), user);
        }
        if (only == null && in.i18n() != null) {
            for (String lang : List.of("zh", "ms")) {
                if (!in.i18n().containsKey(lang)) continue;
                PageInput.Translation t = in.i18n().get(lang);
                if (t == null || blank(t.title()) || blank(t.body())) {
                    versions.retireCurrent(page.getId(), lang);      // no translation: the shop shows English
                } else {
                    Optional<PageVersion> cur = versions.findByPageIdAndLanguageCodeAndCurrentTrue(page.getId(), lang);
                    boolean same = cur.isPresent() && cur.get().getTitle().equals(t.title().trim()) && cur.get().getBody().equals(clean(t.body()));
                    if (!same) publish(page, lang, t.title(), t.body(), user);
                }
            }
        }
        audit.record("page.publish", "page", page.getSlug(), "Saved page " + page.getSlug(),
                Map.of("language", only == null ? "all" : only));
        return adminView(page, s);
    }

    private void publish(Page page, String lang, String title, String body, CurrentUser user) {
        int next = versions.maxVersion(page.getId(), lang) + 1;
        versions.retireCurrent(page.getId(), lang);
        PageVersion v = new PageVersion();
        v.setPageId(page.getId());
        v.setLanguageCode(lang);
        v.setVersionNumber(next);
        v.setTitle(title.trim());
        v.setBody(clean(body));
        v.setCurrent(true);
        v.setPublishedByStaffId(user.userId());
        v.setPublishedByName(user.name());
        v.setPublishedAt(OffsetDateTime.now());
        versions.saveAndFlush(v);
    }

    private AdminPageView adminView(Page page, String requestedSlug) {
        List<PageVersion> en = versions.findTop11ByPageIdAndLanguageCodeOrderByVersionNumberDesc(page.getId(), Lang.DEFAULT);
        PageVersion cur = en.stream().filter(PageVersion::isCurrent).findFirst().orElse(null);
        Map<String, PageInput.Translation> i18n = new LinkedHashMap<>();
        for (String lang : List.of("zh", "ms")) {
            versions.findByPageIdAndLanguageCodeAndCurrentTrue(page.getId(), lang)
                    .ifPresent(v -> i18n.put(lang, new PageInput.Translation(v.getTitle(), v.getBody())));
        }
        List<AdminPageView.Version> history = en.stream().filter(v -> !v.isCurrent()).limit(HISTORY)
                .map(v -> new AdminPageView.Version(v.getPublishedAt(), v.getPublishedByName() == null ? "" : v.getPublishedByName(),
                        v.getTitle(), v.getBody()))
                .toList();
        return new AdminPageView(requestedSlug, cur == null ? "" : cur.getTitle(), cur == null ? "" : cur.getBody(), i18n,
                cur == null ? null : cur.getPublishedAt(), history);
    }

    /** The page under this slug, or under one of its aliases. */
    private Optional<Page> find(String slug) {
        for (String s : candidates(slug)) {
            Optional<Page> p = pages.findBySlug(s);
            if (p.isPresent()) return p;
        }
        return Optional.empty();
    }

    static List<String> candidates(String slug) {
        String s = normalize(slug);
        List<String> out = new java.util.ArrayList<>();
        out.add(s);
        out.addAll(ALIASES.getOrDefault(s, List.of()));
        return out;
    }

    private static String clean(String body) {
        return body.replace("\r\n", "\n").trim();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String normalize(String slug) {
        return slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
    }
}
