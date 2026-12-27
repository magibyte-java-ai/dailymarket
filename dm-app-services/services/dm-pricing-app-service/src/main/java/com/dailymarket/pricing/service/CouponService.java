package com.dailymarket.pricing.service;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.PricingEvents.CouponChangedEvent;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.pricing.domain.Coupon;
import com.dailymarket.pricing.domain.CouponText;
import com.dailymarket.pricing.domain.DiscountType;
import com.dailymarket.pricing.dto.AdminCouponView;
import com.dailymarket.pricing.dto.CouponSaveRequest;
import com.dailymarket.pricing.dto.CouponValidateRequest;
import com.dailymarket.pricing.dto.CouponValidation;
import com.dailymarket.pricing.dto.PromoView;
import com.dailymarket.pricing.mapper.CouponMapper;
import com.dailymarket.pricing.repository.CouponRepository;
import com.dailymarket.pricing.repository.PricingJdbcRepository;
import com.dailymarket.pricing.service.quote.CouponRules;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Promo codes: storefront list, validation for the cart, admin CRUD (events + audit). */
@Service
public class CouponService {

    public static final Set<String> LANGS = Set.of("zh", "ms");
    /** Admin form rule (prototype submitCoupon): 4–15 capital letters or digits. */
    private static final Pattern CODE = Pattern.compile("^[A-Z0-9]{4,15}$");
    private static final Map<String, Integer> STATE_RANK = Map.of("active", 0, "upcoming", 1, "used", 2, "expired", 3);

    private final CouponRepository coupons;
    private final PricingJdbcRepository jdbc;
    private final PricingRules rules;
    private final CouponMapper mapper;
    private final OutboxPublisher outbox;
    private final AdminAudit audit;

    public CouponService(CouponRepository coupons, PricingJdbcRepository jdbc, PricingRules rules, CouponMapper mapper,
                         OutboxPublisher outbox, AdminAudit audit) {
        this.coupons = coupons;
        this.jdbc = jdbc;
        this.rules = rules;
        this.mapper = mapper;
        this.outbox = outbox;
        this.audit = audit;
    }

    public static CouponRules.Facts facts(Coupon c) {
        return new CouponRules.Facts(c.getCode(), c.isActive(), c.getStartsOn(), c.getExpiresOn(), c.getMinSpend(),
                c.getMaxUsesPerCustomer(), c.getMaxUsesTotal(), c.isFirstOrderOnly());
    }

    /** API coupon type: the database's {@code freeship} is {@code shipping} in the API (prototype). */
    public static String apiType(DiscountType t) {
        return t == DiscountType.FREESHIP ? "shipping" : t.dbValue();
    }

    /** API → database coupon type ({@code shipping} and {@code freeship} both mean free delivery); null if unknown. */
    public static DiscountType dbType(String apiType) {
        if (apiType == null) return null;
        return switch (apiType.toLowerCase()) {
            case "shipping", "freeship" -> DiscountType.FREESHIP;
            case "percent" -> DiscountType.PERCENT;
            case "fixed" -> DiscountType.FIXED;
            default -> null;
        };
    }

    // ------------------------------------------------------------------ storefront

    /**
     * GET /promotions: active codes (and ones that expired in the last 30 days) with this shopper's usage.
     * state: active | upcoming | used | expired; {@code ?state=} filters (used-up = used). Sorted by state.
     */
    @Transactional(readOnly = true)
    public List<PromoView> listForShopper(CurrentUser user, String state) {
        String lang = Lang.current();
        LocalDate today = rules.today();
        boolean customer = user.isAuthenticated() && user.isCustomer();
        Map<Long, Integer> used = customer ? jdbc.usageOfCustomer(user.userId()) : Map.of();
        String filter = state == null || state.isBlank() ? null : "used-up".equalsIgnoreCase(state) ? "used" : state.toLowerCase();
        List<PromoView> out = new ArrayList<>();
        for (Coupon c : coupons.findVisible(today.minusDays(30))) {
            int u = used.getOrDefault(c.getId(), 0);
            int remaining = Math.max(0, c.getMaxUsesPerCustomer() - u);
            String s = shopperState(c, u, today);
            if (filter != null && !filter.equals(s)) continue;
            out.add(new PromoView(c.getCode(), c.title(lang), c.label(lang), apiType(c.getDiscountType()),
                    c.getDiscountValue(), c.getMinSpend(), c.getMaxUsesPerCustomer(), u, remaining, c.getExpiresOn(), s));
        }
        out.sort(Comparator.comparingInt(p -> STATE_RANK.getOrDefault(p.state(), 9)));
        return out;
    }

    /** Shopper's view of a code (prototype promoView): expired, upcoming, used (no uses left for them) or active. */
    static String shopperState(Coupon c, int usedByShopper, LocalDate today) {
        if (today.isAfter(c.getExpiresOn())) return "expired";
        if (c.getStartsOn() != null && today.isBefore(c.getStartsOn())) return "upcoming";
        return usedByShopper >= c.getMaxUsesPerCustomer() ? "used" : "active";
    }

    /** POST /internal/coupons/validate. */
    @Transactional(readOnly = true)
    public CouponValidation validate(CouponValidateRequest req) {
        String lang = Lang.current();
        Coupon c = coupons.findByCode(req.code().trim()).orElse(null);
        CouponRules.Usage usage = c == null ? CouponRules.Usage.NONE : QuoteService.toUsage(jdbc.usage(c.getId(), req.customerId()));
        CouponRules.Check check = CouponRules.check(req.code(), c == null ? null : facts(c), usage, req.customerId(),
                req.subtotal(), rules.today());
        if (c == null) {
            return new CouponValidation(false, req.code().trim().toUpperCase(), null, null, null, null, check.reason(),
                    check.message(), null, null, null, null, null);
        }
        return new CouponValidation(check.valid(), c.getCode(), c.title(lang), c.label(lang), apiType(c.getDiscountType()),
                c.getDiscountValue(), check.reason(), check.message(), c.getMinSpend(), c.getMaxUsesPerCustomer(),
                usage.usedByCustomer(), CouponRules.remaining(facts(c), usage), c.getExpiresOn());
    }

    // ------------------------------------------------------------------ admin

    /**
     * admin.coupons.list: every code, admin-added ones first, then by code (prototype order). {@code q}, {@code state}
     * (active | used-up | expired | upcoming | off) and {@code type} filter.
     */
    @Transactional(readOnly = true)
    public List<AdminCouponView> adminList(String q, String state, String type) {
        LocalDate today = rules.today();
        DiscountType typeFilter = null;
        if (type != null && !type.isBlank()) {
            typeFilter = dbType(type);
            if (typeFilter == null) throw ApiException.validation("type", "Use percent, fixed or shipping");
        }
        if (state != null && !state.isBlank() && !Set.of("active", "used-up", "expired", "upcoming", "off").contains(state)) {
            throw ApiException.validation("state", "Use active, used-up, expired, upcoming or off");
        }
        List<Coupon> all = coupons.findAll();
        Map<Long, Integer> used = jdbc.totalUsage(all.stream().map(Coupon::getId).toList());
        String needle = q == null || q.isBlank() ? null : q.trim().toLowerCase();
        List<AdminCouponView> out = new ArrayList<>();
        for (Coupon c : all) {
            if (typeFilter != null && c.getDiscountType() != typeFilter) continue;
            if (needle != null && !(c.getCode().toLowerCase().contains(needle) || c.getTitle().toLowerCase().contains(needle)
                    || c.getLabel().toLowerCase().contains(needle))) continue;
            int u = used.getOrDefault(c.getId(), 0);
            AdminCouponView v = mapper.toAdmin(c, u, adminState(c, u, today));
            if (state != null && !state.isBlank() && !state.equals(v.state())) continue;
            out.add(v);
        }
        out.sort(Comparator.comparing((AdminCouponView v) -> !v.custom()).thenComparing(AdminCouponView::code));
        return out;
    }

    /** Result of a save: the view and whether the code was created. */
    public record Saved(AdminCouponView coupon, boolean created) {}

    /**
     * PUT /admin/coupons/:code (prototype submitCoupon rules). {@code isNew} (or If-None-Match: *) creates only:
     * 409 CODE_TAKEN when the code exists; otherwise an unknown code is 404. Fields the form doesn't edit (start date,
     * first-order rule, on/off, total limit, translations) are kept unless sent.
     */
    @Transactional
    public Saved save(String rawCode, CouponSaveRequest req, boolean createOnlyHeader) {
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase();
        boolean createOnly = createOnlyHeader || Boolean.TRUE.equals(req.isNew());
        Coupon c = coupons.findByCode(code).orElse(null);
        if (c != null && createOnly) throw ApiException.conflict("CODE_TAKEN", code + " already exists.");
        if (c == null && !createOnly) throw ApiException.notFound("coupon", code);
        boolean created = c == null;

        LocalDate today = rules.today();
        Map<String, String> errors = new LinkedHashMap<>();
        if (!CODE.matcher(code).matches()) errors.put("code", "4–15 letters or numbers, no spaces.");
        if (req.title() == null || req.title().isBlank()) errors.put("title", "Title is required.");
        if (req.label() == null || req.label().isBlank()) errors.put("label", "Description is required.");
        DiscountType type = dbType(req.type());
        BigDecimal value = req.value() == null ? BigDecimal.ZERO : req.value();
        BigDecimal min = req.min() == null ? BigDecimal.ZERO : req.min();
        if (type == null) {
            errors.put("type", "Choose a discount type.");
        } else if (type == DiscountType.PERCENT) {
            boolean whole = value.stripTrailingZeros().scale() <= 0;
            if (!whole || value.compareTo(BigDecimal.ONE) < 0 || value.compareTo(BigDecimal.valueOf(90)) > 0) {
                errors.put("value", "Percentage must be a whole number from 1 to 90.");
            }
        } else if (type == DiscountType.FIXED) {
            if (value.signum() <= 0) errors.put("value", "Amount must be more than 0.");
            else if (min.signum() > 0 && value.compareTo(min) >= 0) errors.put("value", "Amount off should be less than the minimum spend.");
        }
        if (min.signum() < 0) errors.put("min", "Minimum spend must be 0 or more.");
        if (req.maxUses() == null || req.maxUses() < 1 || req.maxUses() > 99) errors.put("maxUses", "Uses per customer must be 1–99.");
        LocalDate expires = parseDate(req.expiresAt());
        if (expires == null) errors.put("expiresAt", "Choose an expiry date.");
        else if (created && expires.isBefore(today)) errors.put("expiresAt", "Expiry date can't be in the past.");
        LocalDate startsOn = req.startsOn() != null ? req.startsOn() : c == null ? null : c.getStartsOn();
        if (expires != null && startsOn != null && expires.isBefore(startsOn)) {
            errors.put("expiresAt", "Must be on or after the start date.");
        }
        if (req.translations() != null) {
            for (String lang : req.translations().keySet()) {
                if (!LANGS.contains(lang)) errors.put("translations." + lang, "Translations are zh or ms");
            }
        }
        if (!errors.isEmpty()) throw ApiException.validation(errors);
        if (type == DiscountType.FREESHIP) value = BigDecimal.ZERO;

        if (created) {
            c = new Coupon();
            c.setCode(code);
        }
        c.setTitle(req.title().trim());
        c.setLabel(req.label().trim());
        c.setDiscountType(type);
        c.setDiscountValue(value);
        c.setMinSpend(min);
        if (req.maxDiscount() != null) c.setMaxDiscount(req.maxDiscount());
        c.setMaxUsesPerCustomer(req.maxUses());
        if (req.maxUsesTotal() != null) c.setMaxUsesTotal(req.maxUsesTotal());
        if (req.firstOrderOnly() != null) c.setFirstOrderOnly(req.firstOrderOnly());
        c.setStartsOn(startsOn);
        c.setExpiresOn(expires);
        if (req.active() != null) c.setActive(req.active());
        if (req.translations() != null) {
            Map<String, CouponText> texts = c.getTranslations();
            texts.clear();
            req.translations().forEach((lang, t) -> {
                if (t != null && t.title() != null && t.label() != null) texts.put(lang, new CouponText(t.title(), t.label()));
            });
        }
        Coupon saved = coupons.saveAndFlush(c);
        outbox.publish("coupon", saved.getId(), EventTypes.COUPON_CHANGED,
                new CouponChangedEvent(saved.getId(), saved.getCode(), false, Instant.now()));
        audit.record(created ? "coupon.create" : "coupon.update", "coupon", saved.getCode(),
                (created ? "Created" : "Updated") + " promo code " + saved.getCode(),
                Map.of("type", apiType(type), "value", value.toPlainString(), "expiresOn", String.valueOf(expires)));
        int used = jdbc.totalUsage(List.of(saved.getId())).getOrDefault(saved.getId(), 0);
        return new Saved(mapper.toAdmin(saved, used, adminState(saved, used, today)), created);
    }

    /** DELETE /admin/coupons/:code. Built-in codes: 409 BUILT_IN. Codes used on orders are deactivated instead. */
    @Transactional
    public void delete(String rawCode) {
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase();
        Coupon c = coupons.findByCode(code).orElseThrow(() -> ApiException.notFound("coupon", code));
        if (c.isBuiltIn()) throw ApiException.conflict("BUILT_IN", "Built-in demo coupons cannot be deleted.");
        boolean used = jdbc.hasRedemptions(c.getId());
        if (used) {
            c.setActive(false);   // coupon_redemptions references it (ON DELETE RESTRICT): keep history, retire the code
        } else {
            coupons.delete(c);
        }
        outbox.publish("coupon", c.getId(), EventTypes.COUPON_CHANGED, new CouponChangedEvent(c.getId(), c.getCode(), true, Instant.now()));
        audit.record("coupon.delete", "coupon", c.getCode(),
                (used ? "Retired" : "Deleted") + " promo code " + c.getCode(), Map.of("softDelete", used));
    }

    /**
     * Admin state (prototype couponView): off, expired, upcoming, used-up (the total limit, when set, is reached), active.
     * The prototype compares total uses with the per-customer limit; with a real total limit this is the closest
     * correct reading.
     */
    static String adminState(Coupon c, int usedTotal, LocalDate today) {
        if (!c.isActive()) return "off";
        if (today.isAfter(c.getExpiresOn())) return "expired";
        if (c.getStartsOn() != null && today.isBefore(c.getStartsOn())) return "upcoming";
        if (c.getMaxUsesTotal() != null && usedTotal >= c.getMaxUsesTotal()) return "used-up";
        return "active";
    }

    static LocalDate parseDate(String s) {
        if (s == null || s.length() < 10) return null;
        try {
            return LocalDate.parse(s.substring(0, 10));
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
