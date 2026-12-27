package com.dailymarket.pricing.service;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.DatabaseErrors;
import com.dailymarket.platform.events.OrderEvents.OrderCanceledEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.pricing.domain.Coupon;
import com.dailymarket.pricing.repository.CouponRepository;
import com.dailymarket.pricing.repository.PricingJdbcRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Coupon redemptions driven by order events (runs inside the listener's transaction). */
@Service
public class RedemptionService {

    private static final Logger log = LoggerFactory.getLogger(RedemptionService.class);

    private final CouponRepository coupons;
    private final PricingJdbcRepository jdbc;
    private final DatabaseErrors databaseErrors;
    private final ObjectMapper mapper;

    public RedemptionService(CouponRepository coupons, PricingJdbcRepository jdbc, DatabaseErrors databaseErrors, ObjectMapper mapper) {
        this.coupons = coupons;
        this.jdbc = jdbc;
        this.databaseErrors = databaseErrors;
        this.mapper = mapper;
    }

    /**
     * order.placed: hold one redemption for the coupon (the trigger refuses it with PROMO_USED_UP when the limits are
     * reached; that ApiException is a business refusal and goes to the DLT) and keep the priced totals as the order's
     * quote snapshot if checkout didn't store one.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void orderPlaced(OrderCreatedEvent e) {
        if (e.couponCode() != null && !e.couponCode().isBlank() && e.customerId() != null) {
            Coupon c = coupons.findByCode(e.couponCode().trim()).orElse(null);
            if (c == null) {
                log.warn("Order {} used unknown coupon {}: no redemption recorded", e.orderNumber(), e.couponCode());
            } else {
                BigDecimal amount = e.totals() == null || e.totals().discount() == null ? BigDecimal.ZERO : e.totals().discount();
                try {
                    jdbc.insertRedemption(c.getId(), e.orderId(), e.customerId(), amount);
                } catch (DataAccessException ex) {
                    ApiException api = databaseErrors.translate(ex).orElse(null);
                    if (api != null) throw api;
                    throw ex;
                }
            }
        }
        if (e.totals() != null) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("source", "order.placed");
            body.put("orderNumber", e.orderNumber());
            body.put("coupon", e.couponCode());
            body.put("totals", e.totals());
            body.put("items", e.items());
            jdbc.insertSnapshot(UUID.nameUUIDFromBytes(("order:" + e.orderId()).getBytes()), e.orderId(), e.customerId(), json(body));
        }
    }

    /** order.canceled: release the order's redemption so the use counts again. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void orderCanceled(OrderCanceledEvent e) {
        int n = jdbc.releaseRedemptions(e.orderId());
        if (n > 0) log.info("Released {} coupon redemption(s) of canceled order {}", n, e.orderNumber());
    }

    /** order.status_changed → confirmed: the held redemption becomes committed. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void orderConfirmed(Long orderId) {
        jdbc.commitRedemptions(orderId);
    }

    private String json(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
