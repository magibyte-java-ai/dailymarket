package com.dailymarket.pricing.service;

import com.dailymarket.pricing.config.PricingProperties;
import com.dailymarket.pricing.domain.Coupon;
import com.dailymarket.pricing.domain.PromotionType;
import com.dailymarket.pricing.dto.QuoteRequest;
import com.dailymarket.pricing.dto.QuoteResponse;
import com.dailymarket.pricing.repository.CouponRepository;
import com.dailymarket.pricing.repository.PricingJdbcRepository;
import com.dailymarket.pricing.service.quote.CouponRules;
import com.dailymarket.pricing.service.quote.QuoteCalculator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** POST /internal/quotes: gathers rules and coupon facts, delegates the arithmetic to {@link QuoteCalculator}. */
@Service
public class QuoteService {

    private static final Logger log = LoggerFactory.getLogger(QuoteService.class);

    private final PricingRules rules;
    private final CouponRepository coupons;
    private final PricingJdbcRepository jdbc;
    private final PricingProperties props;
    private final ObjectMapper mapper;
    private final QuoteCalculator calculator = new QuoteCalculator();

    public QuoteService(PricingRules rules, CouponRepository coupons, PricingJdbcRepository jdbc,
                        PricingProperties props, ObjectMapper mapper) {
        this.rules = rules;
        this.coupons = coupons;
        this.jdbc = jdbc;
        this.props = props;
        this.mapper = mapper;
    }

    @Transactional
    public QuoteResponse quote(QuoteRequest req) {
        String lang = Lang.current();
        PricingRules.Snapshot snap = rules.current();

        List<QuoteCalculator.Line> lines = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (QuoteRequest.Line l : req.lines()) {
            BigDecimal lineTotal = l.lineTotal() != null ? l.lineTotal()
                    : nz(l.unitPrice()).add(nz(l.optionsPrice())).multiply(BigDecimal.valueOf(l.quantity()));
            Long categoryId = l.categoryId() != null ? l.categoryId() : props.categoryId(l.categorySlug()).orElse(null);
            String taxClass = l.taxClass() != null ? l.taxClass() : props.taxClass(l.categorySlug());
            lines.add(new QuoteCalculator.Line(l.productId(), categoryId, taxClass, l.quantity(), lineTotal));
            subtotal = subtotal.add(lineTotal);
        }

        List<QuoteCalculator.Promo> promos = snap.liveAt(rules.now()).stream()
                .map(p -> new QuoteCalculator.Promo(p.slug(), snap.name(p, lang), PromotionType.valueOf(p.type().toUpperCase()),
                        p.percentOff(), p.amountOff(), p.minSpend(), p.buy(), p.get(), p.categoryId(),
                        new LinkedHashSet<>(p.productIds()), p.priority()))
                .toList();

        QuoteCalculator.Coupon coupon = null;
        String code = req.couponCode() == null || req.couponCode().isBlank() ? null : req.couponCode().trim();
        CouponRules.Check check = null;
        Coupon entity = null;
        if (code != null) {
            entity = coupons.findByCode(code).orElse(null);
            CouponRules.Usage usage = entity == null ? CouponRules.Usage.NONE
                    : toUsage(jdbc.usage(entity.getId(), req.customerId()));
            check = CouponRules.check(code, entity == null ? null : CouponService.facts(entity), usage,
                    req.customerId(), subtotal, rules.today());
            if (check.valid()) {
                coupon = new QuoteCalculator.Coupon(entity.getCode(), entity.getDiscountType(),
                        entity.getDiscountValue(), entity.getMaxDiscount());
            }
        }

        QuoteCalculator.Result r = calculator.calculate(new QuoteCalculator.Input(lines, promos, coupon, snap.taxRates(),
                req.shipping(), req.pointsUsed() == null ? 0 : req.pointsUsed(), req.pointsAmount(), req.walletAmount(),
                req.freeOver()));

        boolean persist = Boolean.TRUE.equals(req.persist());
        QuoteResponse response = QuoteResponse.builder()
                .quoteId(persist ? UUID.randomUUID() : null)
                .subtotal(r.subtotal()).discount(r.discount())
                .promotions(r.promotions().stream().map(a -> new QuoteResponse.PromotionAmount(a.id(), a.name(), a.amount())).toList())
                .promoTotal(r.promoTotal()).shipping(r.shipping()).shippingSaved(r.shippingSaved())
                .sst(r.sst()).taxRate(r.taxRate()).pointsUsed(r.pointsUsed()).pointsAmount(r.pointsAmount())
                .walletAmount(r.walletAmount()).total(r.total())
                .couponCode(entity != null ? entity.getCode() : code)
                .couponApplied(coupon != null && r.couponApplied())
                .couponValid(check == null ? null : check.valid())
                .couponMessage(check == null ? null : check.message())
                .couponReason(check == null ? null : check.reason())
                .build();

        if (persist) {
            if (req.orderId() != null) {
                jdbc.insertSnapshot(response.quoteId(), req.orderId(), req.customerId(), json(response));
            } else {
                // quote_snapshots.order_id is NOT NULL: the ORDER_PLACED consumer stores the snapshot once the order exists
                log.debug("persist=true without orderId: snapshot {} deferred to order.placed", response.quoteId());
            }
        }
        return response;
    }

    private String json(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    static CouponRules.Usage toUsage(PricingJdbcRepository.Usage u) {
        return new CouponRules.Usage(u.usedByCustomer(), u.usedTotal());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
