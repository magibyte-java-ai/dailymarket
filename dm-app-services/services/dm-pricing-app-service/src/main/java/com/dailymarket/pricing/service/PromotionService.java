package com.dailymarket.pricing.service;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.PricingEvents.PromotionChangedEvent;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.pricing.config.PricingProperties;
import com.dailymarket.pricing.domain.Promotion;
import com.dailymarket.pricing.domain.PromotionText;
import com.dailymarket.pricing.domain.PromotionType;
import com.dailymarket.pricing.dto.AdminPromotionView;
import com.dailymarket.pricing.dto.AutomaticPromotionView;
import com.dailymarket.pricing.dto.PromotionSaveRequest;
import com.dailymarket.pricing.repository.PricingJdbcRepository.ActivePromotionRow;
import com.dailymarket.pricing.repository.PromotionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Automatic promotions: storefront list (badges / cart savings) and admin CRUD (events + audit). */
@Service
public class PromotionService {

    private static final Set<String> STATES = Set.of("live", "scheduled", "ended", "off");

    private final PromotionRepository promotions;
    private final PricingRules rules;
    private final ProductLookup products;
    private final PricingProperties props;
    private final OutboxPublisher outbox;
    private final AdminAudit audit;

    public PromotionService(PromotionRepository promotions, PricingRules rules, ProductLookup products,
                            PricingProperties props, OutboxPublisher outbox, AdminAudit audit) {
        this.promotions = promotions;
        this.rules = rules;
        this.products = products;
        this.props = props;
        this.outbox = outbox;
        this.audit = audit;
    }

    /** GET /promotions/automatic: promotions live now (active_promotions view), translated. */
    public List<AutomaticPromotionView> automatic() {
        String lang = Lang.current();
        PricingRules.Snapshot snap = rules.current();
        List<ActivePromotionRow> live = snap.liveAt(rules.now());
        Set<Long> ids = new HashSet<>();
        live.forEach(p -> ids.addAll(p.productIds()));
        Map<Long, String> slugs = ids.isEmpty() ? Map.of() : products.slugs(ids);
        return live.stream().map(p -> {
            PromotionType type = PromotionType.valueOf(p.type().toUpperCase());
            String category = props.categorySlug(p.categoryId()).orElse(p.categoryId() == null ? null : String.valueOf(p.categoryId()));
            return AutomaticPromotionView.builder()
                    .id(p.slug()).name(snap.name(p, lang)).badge(snap.badge(p, lang)).type(type.dbValue())
                    .category(category)
                    .categories(category == null ? List.of() : List.of(category))
                    .productIds(p.productIds().stream().map(slugs::get).toList())
                    .value(valueOf(type, p.percentOff(), p.amountOff()))
                    .min(p.minSpend() != null && p.minSpend().signum() > 0 ? p.minSpend() : null)
                    .buy(p.buy()).get(p.get())
                    .startsAt(p.startsAt() == null ? null : p.startsAt().toString())
                    .endsAt(p.endsAt() == null ? null : p.endsAt().toString())
                    .build();
        }).toList();
    }

    // ------------------------------------------------------------------ admin

    /** admin.promotions.list: every promotion, newest first (not paged, like the prototype). */
    @Transactional(readOnly = true)
    public List<AdminPromotionView> adminList(String q, String state, String type) {
        if (type != null && !type.isBlank() && !Set.of("percent", "bxgy", "threshold").contains(type.toLowerCase())) {
            throw ApiException.validation("type", "Use percent, bxgy or threshold");
        }
        if (state != null && !state.isBlank() && !STATES.contains(state.toLowerCase())) {
            throw ApiException.validation("state", "Use live, scheduled, ended or off");
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<Promotion> all = promotions.findAll(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        String needle = q == null || q.isBlank() ? null : q.trim().toLowerCase();
        List<Promotion> picked = all.stream()
                .filter(p -> needle == null || p.getName().toLowerCase().contains(needle) || p.getSlug().toLowerCase().contains(needle))
                .filter(p -> type == null || type.isBlank() || p.getType().dbValue().equalsIgnoreCase(type))
                .filter(p -> state == null || state.isBlank() || state(p, now).equalsIgnoreCase(state))
                .toList();
        Set<Long> ids = new HashSet<>();
        picked.forEach(pr -> ids.addAll(pr.getProductIds()));
        Map<Long, String> slugs = ids.isEmpty() ? Map.of() : products.slugs(ids);
        return picked.stream().map(pr -> toAdmin(pr, slugs, now)).toList();
    }

    public record Saved(AdminPromotionView promotion, boolean created) {}

    /** PUT /admin/promotions/:id: id is the slug, or "new" to create one (slug derived from the name). */
    @Transactional
    public Saved save(String id, PromotionSaveRequest req) {
        boolean created = "new".equalsIgnoreCase(id);
        Promotion p = created ? new Promotion() : promotions.findBySlug(id).orElse(null);
        if (p == null) throw ApiException.notFound("promotion", id);

        Map<String, String> errors = new LinkedHashMap<>();
        if (req.name() == null || req.name().isBlank()) errors.put("name", "Give the promotion a name.");
        PromotionType type = switch (req.type() == null ? "" : req.type().toLowerCase()) {
            case "percent" -> PromotionType.PERCENT;
            case "bxgy" -> PromotionType.BXGY;
            case "threshold" -> PromotionType.THRESHOLD;
            default -> null;
        };
        if (type == null) errors.put("type", "Choose a type.");
        List<String> productRefs = req.productIds() == null ? List.of()
                : req.productIds().stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
        String categorySlug = req.category() == null || req.category().isBlank() ? null : req.category().trim();
        if (type == PromotionType.PERCENT && categorySlug == null && productRefs.isEmpty()) {
            errors.put("category", "Choose a category or products for % off.");
        }
        if (type == PromotionType.BXGY && productRefs.isEmpty()) errors.put("productIds", "Enter the product ID for Buy X get Y.");
        Long categoryId = null;
        if (categorySlug != null) {
            categoryId = props.categoryId(categorySlug).orElse(null);
            if (categoryId == null && categorySlug.chars().allMatch(Character::isDigit)) categoryId = Long.parseLong(categorySlug);
            if (categoryId == null) errors.put("category", "Unknown category: " + categorySlug + ".");
        }
        BigDecimal value = req.value() == null ? BigDecimal.ZERO : req.value();
        BigDecimal min = req.min() == null ? BigDecimal.ZERO : req.min();
        int buy = req.buyQty() == null || req.buyQty() < 1 ? 1 : req.buyQty();
        int get = req.freeQty() == null || req.freeQty() < 1 ? 1 : req.freeQty();
        if (type == PromotionType.PERCENT && (value.signum() <= 0 || value.compareTo(BigDecimal.valueOf(100)) > 0)) {
            errors.put("value", "A percentage between 1 and 100.");
        }
        if (type == PromotionType.THRESHOLD) {
            if (value.signum() <= 0) errors.put("value", "An amount more than 0.");
            if (min.signum() <= 0) errors.put("min", "A minimum spend more than 0.");
        }
        if (min.signum() < 0) errors.put("min", "Minimum spend must be 0 or more.");
        ZoneId zone = props.zoneId();
        OffsetDateTime startsAt = parseInstant(req.startsAt(), false, zone, "startsAt", "Choose a start date.", errors);
        OffsetDateTime endsAt = parseInstant(req.endsAt(), true, zone, "endsAt", "Choose an end date.", errors);
        if (startsAt != null && endsAt != null && !endsAt.isAfter(startsAt)) errors.put("endsAt", "End date must be after the start date.");
        if (req.translations() != null) {
            for (String lang : req.translations().keySet()) {
                if (!CouponService.LANGS.contains(lang)) errors.put("translations." + lang, "Translations are zh or ms");
            }
        }
        if (!errors.isEmpty()) throw ApiException.validation(errors);

        Set<Long> productIds = productRefs.isEmpty() ? Set.of() : products.ids(productRefs);
        if (created) p.setSlug(uniqueSlug(slugify(req.name())));
        p.setName(req.name().trim());
        p.setType(type);
        p.setPercentOff(type == PromotionType.PERCENT ? value : null);
        p.setAmountOff(type == PromotionType.THRESHOLD ? value : null);
        p.setBuyQuantity(type == PromotionType.BXGY ? (short) buy : null);
        p.setGetQuantity(type == PromotionType.BXGY ? (short) get : null);
        p.setMinSpend(min);
        p.setBadge(req.badge() != null && !req.badge().isBlank() ? req.badge().trim() : defaultBadge(type, value, buy, get));
        p.setCategoryId(categoryId);
        if (req.priority() != null) p.setPriority(req.priority());
        p.setStartsAt(startsAt);
        p.setEndsAt(endsAt);
        p.setActive(req.active() == null || req.active());
        p.getProductIds().clear();
        p.getProductIds().addAll(productIds);
        if (req.translations() != null) {
            Map<String, PromotionText> texts = p.getTranslations();
            texts.clear();
            req.translations().forEach((lang, t) -> {
                if (t != null && t.name() != null) texts.put(lang, new PromotionText(t.name(), t.badge()));
            });
        }
        Promotion saved = promotions.saveAndFlush(p);
        outbox.publish("promotion", saved.getId(), EventTypes.PROMOTION_CHANGED,
                new PromotionChangedEvent(saved.getId(), saved.getSlug(), false, Instant.now()));
        audit.record(created ? "promotion.create" : "promotion.update", "promotion", saved.getSlug(),
                (created ? "Created" : "Updated") + " promotion " + saved.getName(),
                Map.of("type", type.dbValue(), "startsAt", String.valueOf(startsAt), "endsAt", String.valueOf(endsAt)));
        rules.evict();
        Map<Long, String> slugs = productIds.isEmpty() ? Map.of() : products.slugs(productIds);
        return new Saved(toAdmin(saved, slugs, OffsetDateTime.now(ZoneOffset.UTC)), created);
    }

    @Transactional
    public void delete(String id) {
        Promotion p = promotions.findBySlug(id).orElseThrow(() -> ApiException.notFound("promotion", id));
        promotions.delete(p);
        outbox.publish("promotion", p.getId(), EventTypes.PROMOTION_CHANGED,
                new PromotionChangedEvent(p.getId(), p.getSlug(), true, Instant.now()));
        audit.record("promotion.delete", "promotion", p.getSlug(), "Deleted promotion " + p.getName());
        rules.evict();
    }

    /** LIVE / SCHEDULED / ENDED / OFF (prototype promotionView); blank dates are open-ended. */
    static String state(Promotion p, OffsetDateTime now) {
        if (!p.isActive()) return "off";
        if (p.getEndsAt() != null && !now.isBefore(p.getEndsAt())) return "ended";
        if (p.getStartsAt() != null && now.isBefore(p.getStartsAt())) return "scheduled";
        return "live";
    }

    static String defaultBadge(PromotionType type, BigDecimal value, int buy, int get) {
        return switch (type) {
            case PERCENT -> "-" + value.stripTrailingZeros().toPlainString() + "%";
            case BXGY -> "B" + buy + "F" + get;
            case THRESHOLD -> null;
        };
    }

    private static BigDecimal valueOf(PromotionType type, BigDecimal percentOff, BigDecimal amountOff) {
        BigDecimal v = type == PromotionType.PERCENT ? percentOff : type == PromotionType.THRESHOLD ? amountOff : null;
        return v == null ? BigDecimal.ZERO : v;
    }

    private AdminPromotionView toAdmin(Promotion p, Map<Long, String> slugs, OffsetDateTime now) {
        ZoneId zone = props.zoneId();
        Map<String, AdminPromotionView.TextDto> texts = new HashMap<>();
        p.getTranslations().forEach((lang, t) -> texts.put(lang, new AdminPromotionView.TextDto(t.getName(), t.getBadge())));
        List<String> productSlugs = new ArrayList<>(p.getProductIds().stream().map(id -> slugs.getOrDefault(id, String.valueOf(id))).toList());
        productSlugs.sort(Comparator.naturalOrder());
        return AdminPromotionView.builder()
                .id(p.getSlug()).name(p.getName()).type(p.getType().dbValue())
                .category(props.categorySlug(p.getCategoryId()).orElse(p.getCategoryId() == null ? "" : String.valueOf(p.getCategoryId())))
                .productIds(productSlugs)
                .value(valueOf(p.getType(), p.getPercentOff(), p.getAmountOff()))
                .min(p.getMinSpend() == null ? BigDecimal.ZERO : p.getMinSpend())
                .buy(p.getBuyQuantity() == null ? 1 : p.getBuyQuantity().intValue())
                .get(p.getGetQuantity() == null ? 1 : p.getGetQuantity().intValue())
                .startsAt(p.getStartsAt() == null ? "" : p.getStartsAt().atZoneSameInstant(zone).toLocalDate().toString())
                .endsAt(p.getEndsAt() == null ? "" : p.getEndsAt().minusSeconds(1).atZoneSameInstant(zone).toLocalDate().toString())
                .active(p.isActive()).state(state(p, now))
                .badge(p.getBadge()).priority(p.getPriority()).translations(texts)
                .build();
    }

    /**
     * Blank → null (open-ended). "2026-11-23" = start of that day, or for an end date the start of the next day (MYT);
     * otherwise an ISO date-time.
     */
    static OffsetDateTime parseInstant(String value, boolean end, ZoneId zone, String field, String message, Map<String, String> errors) {
        if (value == null || value.isBlank()) return null;
        String v = value.trim();
        try {
            if (v.length() == 10) {
                LocalDate d = LocalDate.parse(v);
                return (end ? d.plusDays(1) : d).atStartOfDay(zone).toOffsetDateTime();
            }
            return OffsetDateTime.parse(v);
        } catch (DateTimeParseException e) {
            errors.put(field, message);
            return null;
        }
    }

    static String slugify(String name) {
        String s = name.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        if (s.length() > 50) s = s.substring(0, 50).replaceAll("-+$", "");
        return s.isEmpty() ? "promo" : s;
    }

    private String uniqueSlug(String base) {
        String slug = base;
        for (int i = 2; promotions.existsBySlug(slug); i++) slug = base + "-" + i;
        return slug;
    }
}
