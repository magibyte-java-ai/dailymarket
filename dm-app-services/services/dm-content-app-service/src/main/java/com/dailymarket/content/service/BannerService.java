package com.dailymarket.content.service;

import com.dailymarket.content.config.ContentProperties;
import com.dailymarket.content.config.Lang;
import com.dailymarket.content.domain.Banner;
import com.dailymarket.content.dto.BannerInput;
import com.dailymarket.content.dto.BannerView;
import com.dailymarket.content.dto.ReorderRequest;
import com.dailymarket.content.repository.BannerRepository;
import com.dailymarket.content.repository.TranslationRepository;
import com.dailymarket.content.repository.TranslationRepository.Table;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.CatalogEvents.BannerChangedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.web.PageQuery;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Home banners: live list for the storefront, admin table, save/delete/reorder (BannerChangedEvent + audit). */
@Service
public class BannerService {

    static final Map<String, String> SORTABLE = Map.of("sort", "sortOrder", "title", "title", "updatedAt", "updatedAt",
            "startsAt", "startsAt", "endsAt", "endsAt");

    private final BannerRepository banners;
    private final TranslationRepository translations;
    private final OutboxPublisher outbox;
    private final AdminAudit audit;
    private final ContentProperties props;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public BannerService(BannerRepository banners, TranslationRepository translations, OutboxPublisher outbox,
                         AdminAudit audit, ContentProperties props) {
        this(banners, translations, outbox, audit, props, Clock.systemUTC());
    }

    BannerService(BannerRepository banners, TranslationRepository translations, OutboxPublisher outbox,
                  AdminAudit audit, ContentProperties props, Clock clock) {
        this.banners = banners;
        this.translations = translations;
        this.outbox = outbox;
        this.audit = audit;
        this.props = props;
        this.clock = clock;
    }

    /** catalog.banners: active banners inside their schedule, in display order. */
    @Transactional(readOnly = true)
    public List<BannerView> live(String lang) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<Banner> list = banners.findByActiveTrueOrderBySortOrderAscIdAsc().stream().filter(b -> b.isLive(now)).toList();
        Map<Long, Map<String, String>> tr = translations.find(Table.BANNER, list.stream().map(Banner::getId).toList(), lang);
        return list.stream().map(b -> view(b, tr.getOrDefault(b.getId(), Map.of()), null, null)).toList();
    }

    /** admin.banners.list: q (title/id), status = live | scheduled | expired | inactive, PageQuery. */
    @Transactional(readOnly = true)
    public Page<BannerView> adminList(String q, String status, PageQuery page) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        Specification<Banner> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                where.add(cb.or(cb.like(cb.lower(root.get("title")), like), cb.like(cb.lower(root.get("slug").as(String.class)), like)));
            }
            if (status != null && !status.isBlank()) {
                switch (status) {
                    case "inactive" -> where.add(cb.isFalse(root.get("active")));
                    case "scheduled" -> where.add(cb.and(cb.isTrue(root.get("active")), cb.greaterThan(root.get("startsAt"), now)));
                    case "expired" -> where.add(cb.lessThanOrEqualTo(root.get("endsAt"), now));
                    case "live" -> where.add(cb.and(cb.isTrue(root.get("active")),
                            cb.or(cb.isNull(root.get("startsAt")), cb.lessThanOrEqualTo(root.get("startsAt"), now)),
                            cb.or(cb.isNull(root.get("endsAt")), cb.greaterThan(root.get("endsAt"), now))));
                    default -> throw ApiException.validation("status", "status is one of: live, scheduled, expired, inactive");
                }
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<Banner> result = banners.findAll(spec, page.toPageable(SORTABLE, Sort.by("sortOrder", "id")));
        Map<Long, Map<String, Map<String, String>>> all = translations.findAll(Table.BANNER, result.getContent().stream().map(Banner::getId).toList());
        return result.map(b -> view(b, Map.of(), i18n(all.get(b.getId())), b.isLive(now)));
    }

    /** admin.banners.save: id = banner slug, or "new". */
    @Transactional
    public BannerView save(String id, BannerInput in) {
        boolean create = "new".equalsIgnoreCase(id);
        Banner b;
        if (create) {
            BannerRules.check(in, null);
            // like the prototype: the id comes from the headline, made unique ("weekly-deals-2")
            String base = in.id() != null ? in.id() : slugify(in.title());
            String slug = base;
            for (int n = 2; banners.existsBySlug(slug); n++) {
                if (in.id() != null) throw ApiException.conflict("ID_TAKEN", "A banner with ID “" + slug + "” already exists.");
                slug = base + "-" + n;
            }
            b = new Banner();
            b.setSlug(slug);
            b.setSortOrder(in.sort() != null ? in.sort() : banners.findAllByOrderBySortOrderAscIdAsc().stream()
                    .mapToInt(Banner::getSortOrder).max().orElse(0) + 1);
        } else {
            b = banners.findBySlug(normalize(id)).orElseThrow(() -> ApiException.notFound("Banner", id));
            BannerRules.check(in, b.getTheme());
        }
        b.setTitle(in.title().trim());
        b.setBodyText(blankToNull(in.text()));
        b.setCtaLabel(blankToNull(in.cta()));
        b.setLinkUrl(in.href() == null ? "" : in.href().trim());
        b.setTheme(in.theme() == null || in.theme().isBlank() ? "teal" : in.theme().trim());
        b.setImageUrl(props.key(blankToNull(in.image())));
        b.setActive(in.active() == null || in.active());
        b.setStartsAt(BannerRules.start(in.startsAt()));
        b.setEndsAt(BannerRules.end(in.endsAt()));
        if (in.sort() != null) b.setSortOrder(in.sort());
        Banner saved = banners.saveAndFlush(b);
        if (in.i18n() != null) {
            in.i18n().forEach((lang, t) -> {
                Map<String, String> v = new HashMap<>();
                if (t != null) {
                    v.put("title", t.title());
                    v.put("body_text", t.text());
                    v.put("cta_label", t.cta());
                }
                translations.upsert(Table.BANNER, saved.getId(), lang, v);
            });
        }
        publish(saved, false);
        audit.record(create ? "banner.create" : "banner.update", "banner", saved.getSlug(),
                (create ? "Added banner " : "Updated banner ") + saved.getTitle(),
                Map.of("active", saved.isActive(), "sort", saved.getSortOrder()));
        Map<Long, Map<String, Map<String, String>>> all = translations.findAll(Table.BANNER, List.of(saved.getId()));
        return view(saved, Map.of(), i18n(all.get(saved.getId())), saved.isLive(OffsetDateTime.now(clock)));
    }

    @Transactional
    public void delete(String id) {
        Banner b = banners.findBySlug(normalize(id)).orElseThrow(() -> ApiException.notFound("Banner", id));
        publish(b, true);
        audit.record("banner.delete", "banner", b.getSlug(), "Deleted banner " + b.getTitle());
        banners.delete(b);
        banners.flush();
        // renumber the rest 1..n, like the prototype
        int sort = 1;
        for (Banner rest : banners.findAllByOrderBySortOrderAscIdAsc()) {
            if (rest.getSortOrder() != sort) rest.setSortOrder(sort);
            sort++;
        }
    }

    /** admin.banners.reorder: listed banners first, in the given order; banners not listed keep their relative order after them. */
    @Transactional
    public List<String> reorder(ReorderRequest req) {
        List<Banner> all = banners.findAllByOrderBySortOrderAscIdAsc();
        Map<String, Banner> bySlug = new LinkedHashMap<>();
        all.forEach(b -> bySlug.put(b.getSlug().toLowerCase(Locale.ROOT), b));
        Set<String> wanted = new LinkedHashSet<>();
        for (String s : req.order()) {
            String slug = normalize(s);
            if (!bySlug.containsKey(slug)) throw ApiException.validation("order", "Unknown banner “" + s + "”.");
            if (!wanted.add(slug)) throw ApiException.validation("order", "Banner “" + s + "” is listed twice.");
        }
        List<Banner> ordered = new ArrayList<>();
        wanted.forEach(s -> ordered.add(bySlug.get(s)));
        all.stream().filter(b -> !wanted.contains(b.getSlug().toLowerCase(Locale.ROOT))).forEach(ordered::add);
        int sort = 1;
        for (Banner b : ordered) {
            if (b.getSortOrder() != sort) {
                b.setSortOrder(sort);
                publish(b, false);
            }
            sort++;
        }
        List<String> order = ordered.stream().map(Banner::getSlug).toList();
        audit.record("banner.reorder", "banner", "all", "Reordered home banners", Map.of("order", order));
        return order;
    }

    private void publish(Banner b, boolean deleted) {
        outbox.publish("banner", b.getId(), EventTypes.BANNER_CHANGED, new BannerChangedEvent(b.getId(), deleted, Instant.now(clock)));
    }

    private BannerView view(Banner b, Map<String, String> tr, Map<String, BannerInput.Translation> i18n, Boolean live) {
        return BannerView.builder()
                .id(b.getSlug())
                .title(Lang.pick(tr.get("title"), b.getTitle()))
                .text(Lang.pick(tr.get("body_text"), b.getBodyText()))
                .cta(Lang.pick(tr.get("cta_label"), b.getCtaLabel()))
                .href(BannerRules.href(b.getLinkUrl())).theme(b.getTheme()).image(props.url(b.getImageUrl()))
                .active(b.isActive()).startsAt(BannerRules.format(b.getStartsAt())).endsAt(BannerRules.format(b.getEndsAt()))
                .sort(b.getSortOrder())
                .live(live).i18n(i18n)
                .build();
    }

    private static Map<String, BannerInput.Translation> i18n(Map<String, Map<String, String>> byLang) {
        Map<String, BannerInput.Translation> out = new LinkedHashMap<>();
        if (byLang != null) byLang.forEach((l, c) -> out.put(l, new BannerInput.Translation(c.get("title"), c.get("body_text"), c.get("cta_label"))));
        return out;
    }

    static String slugify(String title) {
        String s = title == null ? "" : java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        if (s.isEmpty()) throw ApiException.validation("id", "Give the banner an ID (letters, digits and dashes).");
        return s.length() > 60 ? s.substring(0, 60).replaceAll("-+$", "") : s;
    }

    private static String normalize(String slug) {
        return slug == null ? null : slug.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}