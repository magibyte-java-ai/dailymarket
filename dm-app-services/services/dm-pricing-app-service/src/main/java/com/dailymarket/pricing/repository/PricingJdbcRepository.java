package com.dailymarket.pricing.repository;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Native SQL for the views (active_promotions, coupon_usage), daterange tax rates, the append-only quote snapshots
 * and coupon redemptions (whose usage limits are enforced by the trg_coupon_redemptions_limits trigger).
 */
@Repository
public class PricingJdbcRepository {

    private final JdbcTemplate jdbc;

    public PricingJdbcRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record ActivePromotionRow(Long id, String slug, String name, String badge, String type,
                                     BigDecimal percentOff, BigDecimal amountOff, BigDecimal minSpend,
                                     Integer buy, Integer get, Long categoryId, int priority,
                                     OffsetDateTime startsAt, OffsetDateTime endsAt, List<Long> productIds) {}

    public record Usage(int usedByCustomer, int usedTotal) {}

    public List<ActivePromotionRow> activePromotions() {
        return jdbc.query("""
                SELECT id, slug, name, badge, promotion_type, percent_off, amount_off, min_spend, buy_quantity,
                       get_quantity, category_id, priority, starts_at, ends_at, product_ids
                  FROM active_promotions ORDER BY priority, id
                """, (rs, i) -> new ActivePromotionRow(
                rs.getLong("id"), rs.getString("slug"), rs.getString("name"), rs.getString("badge"),
                rs.getString("promotion_type"), rs.getBigDecimal("percent_off"), rs.getBigDecimal("amount_off"),
                rs.getBigDecimal("min_spend"), (Integer) intOrNull(rs, "buy_quantity"), (Integer) intOrNull(rs, "get_quantity"),
                (Long) longOrNull(rs, "category_id"), rs.getInt("priority"),
                rs.getObject("starts_at", OffsetDateTime.class), rs.getObject("ends_at", OffsetDateTime.class),
                longs(rs.getArray("product_ids"))));
    }

    /** Translations of the given promotions: promotionId → lang → [name, badge]. */
    public Map<Long, Map<String, String[]>> promotionTranslations(List<Long> ids) {
        Map<Long, Map<String, String[]>> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        jdbc.query("SELECT promotion_id, language_code, name, badge FROM promotion_translations WHERE promotion_id = ANY (?)",
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("bigint", ids.toArray())),
                rs -> {
                    out.computeIfAbsent(rs.getLong(1), k -> new HashMap<>())
                       .put(rs.getString(2), new String[] {rs.getString(3), rs.getString(4)});
                });
        return out;
    }

    /** tax class → rate percent, for the rates valid on {@code day}. */
    public Map<String, BigDecimal> taxRates(LocalDate day) {
        Map<String, BigDecimal> out = new HashMap<>();
        jdbc.query("SELECT tax_class, rate_percent FROM tax_rates WHERE valid_during @> ?::date",
                ps -> ps.setObject(1, day),
                rs -> {
                    out.put(rs.getString(1), rs.getBigDecimal(2));
                });
        return out;
    }

    public Usage usage(long couponId, Long customerId) {
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE customer_id = ?) AS by_customer, count(*) AS total
                  FROM coupon_redemptions WHERE coupon_id = ? AND status <> 'released'
                """, (rs, i) -> new Usage(rs.getInt(1), rs.getInt(2)), customerId == null ? -1L : customerId, couponId);
    }

    /** couponId → times used by this customer (coupon_usage view). */
    public Map<Long, Integer> usageOfCustomer(long customerId) {
        Map<Long, Integer> out = new HashMap<>();
        jdbc.query("SELECT coupon_id, times_used FROM coupon_usage WHERE customer_id = ?",
                ps -> ps.setLong(1, customerId),
                rs -> {
                    out.put(rs.getLong(1), rs.getInt(2));
                });
        return out;
    }

    /** couponId → total live redemptions, for the given coupons. */
    public Map<Long, Integer> totalUsage(List<Long> couponIds) {
        Map<Long, Integer> out = new HashMap<>();
        if (couponIds.isEmpty()) return out;
        jdbc.query("""
                SELECT coupon_id, count(*) FROM coupon_redemptions
                 WHERE coupon_id = ANY (?) AND status <> 'released' GROUP BY coupon_id
                """,
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("bigint", couponIds.toArray())),
                rs -> {
                    out.put(rs.getLong(1), rs.getInt(2));
                });
        return out;
    }

    public boolean hasRedemptions(long couponId) {
        Boolean b = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM coupon_redemptions WHERE coupon_id = ?)", Boolean.class, couponId);
        return Boolean.TRUE.equals(b);
    }

    /** @return true if inserted (false: a snapshot for this quote or order already exists). */
    public boolean insertSnapshot(UUID quoteId, long orderId, Long customerId, String json) {
        return jdbc.update("""
                INSERT INTO quote_snapshots (quote_id, order_id, customer_id, quote_body)
                VALUES (?, ?, ?, ?::jsonb) ON CONFLICT DO NOTHING
                """, quoteId, orderId, customerId, json) == 1;
    }

    /** Throws PROMO_USED_UP (check_violation from the trigger) when the limits are reached. */
    public int insertRedemption(long couponId, long orderId, long customerId, BigDecimal amount) {
        return jdbc.update("""
                INSERT INTO coupon_redemptions (coupon_id, order_id, customer_id, discount_amount, status)
                VALUES (?, ?, ?, ?, 'held') ON CONFLICT (coupon_id, order_id) DO NOTHING
                """, couponId, orderId, customerId, amount);
    }

    public int releaseRedemptions(long orderId) {
        return jdbc.update("UPDATE coupon_redemptions SET status = 'released' WHERE order_id = ? AND status <> 'released'", orderId);
    }

    public int commitRedemptions(long orderId) {
        return jdbc.update("UPDATE coupon_redemptions SET status = 'committed' WHERE order_id = ? AND status = 'held'", orderId);
    }

    private static Object intOrNull(ResultSet rs, String col) throws SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    private static Object longOrNull(ResultSet rs, String col) throws SQLException {
        long v = rs.getLong(col);
        return rs.wasNull() ? null : v;
    }

    private static List<Long> longs(Array array) throws SQLException {
        List<Long> out = new ArrayList<>();
        if (array == null) return out;
        Object raw = array.getArray();
        if (raw instanceof Object[] values) {
            for (Object v : values) if (v != null) out.add(((Number) v).longValue());
        }
        return out;
    }
}
