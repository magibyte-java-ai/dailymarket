package com.dailymarket.inventory.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Hot counters with atomic SQL (CONVENTIONS §3): every change is one conditional UPDATE, never read-modify-write.
 * 0 rows updated means "not enough" (or the row doesn't exist). Flash-sale items spread their stock over
 * {@code stock_buckets}; the level row keeps the totals so the stock_availability view stays correct.
 */
@Repository
public class StockCommands {

    private final JdbcTemplate jdbc;

    public StockCommands(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A candidate level for a reservation, most available first. */
    public record Candidate(long levelId, long storeId, int bucketCount, int available) {}

    /** Item row: product + variant (pack) or the grams pool (variantId null), active stores only. */
    public List<Candidate> candidates(long productId, Long variantId) {
        String sql = """
                SELECT l.id, l.store_id, l.bucket_count, l.on_hand_quantity - l.reserved_quantity AS available
                  FROM stock_levels l JOIN stores s ON s.id = l.store_id
                 WHERE s.is_active AND l.product_id = ? AND l.variant_id IS NOT DISTINCT FROM ?
                 ORDER BY available DESC, l.id
                """;
        return jdbc.query(sql, (rs, i) -> new Candidate(rs.getLong(1), rs.getLong(2), rs.getInt(3), rs.getInt(4)),
                productId, variantId);
    }

    public boolean reserveLevel(long levelId, int qty) {
        return jdbc.update("""
                UPDATE stock_levels SET reserved_quantity = reserved_quantity + ?
                 WHERE id = ? AND on_hand_quantity - reserved_quantity >= ?
                """, qty, levelId, qty) == 1;
    }

    public boolean releaseLevel(long levelId, int qty) {
        return jdbc.update("""
                UPDATE stock_levels SET reserved_quantity = reserved_quantity - ?
                 WHERE id = ? AND reserved_quantity >= ?
                """, qty, levelId, qty) == 1;
    }

    /** Reserved → sold: both counters go down. @return on_hand after, or null if the row didn't have it reserved. */
    public Integer commitLevel(long levelId, int qty) {
        List<Integer> after = jdbc.queryForList("""
                UPDATE stock_levels SET on_hand_quantity = on_hand_quantity - ?, reserved_quantity = reserved_quantity - ?
                 WHERE id = ? AND reserved_quantity >= ? AND on_hand_quantity >= ?
                RETURNING on_hand_quantity
                """, Integer.class, qty, qty, levelId, qty, qty);
        return after.isEmpty() ? null : after.get(0);
    }

    /** Physical change (receive, count, return…). @return on_hand after, or null if it would go below reserved. */
    public Integer addOnHand(long levelId, int delta) {
        List<Integer> after = jdbc.queryForList("""
                UPDATE stock_levels SET on_hand_quantity = on_hand_quantity + ?
                 WHERE id = ? AND on_hand_quantity + ? >= reserved_quantity
                RETURNING on_hand_quantity
                """, Integer.class, delta, levelId, delta);
        return after.isEmpty() ? null : after.get(0);
    }

    public void setLowThreshold(long levelId, Integer threshold) {
        jdbc.update("UPDATE stock_levels SET low_stock_threshold = ? WHERE id = ?", threshold, levelId);
    }

    // ---------------------------------------------------------------- buckets

    public boolean reserveBucket(long levelId, int bucket, int qty) {
        return jdbc.update("""
                UPDATE stock_buckets SET reserved_quantity = reserved_quantity + ?
                 WHERE stock_level_id = ? AND bucket_number = ? AND on_hand_quantity - reserved_quantity >= ?
                """, qty, levelId, bucket, qty) == 1;
    }

    public boolean releaseBucket(long levelId, int bucket, int qty) {
        return jdbc.update("""
                UPDATE stock_buckets SET reserved_quantity = reserved_quantity - ?
                 WHERE stock_level_id = ? AND bucket_number = ? AND reserved_quantity >= ?
                """, qty, levelId, bucket, qty) == 1;
    }

    public boolean commitBucket(long levelId, int bucket, int qty) {
        return jdbc.update("""
                UPDATE stock_buckets SET on_hand_quantity = on_hand_quantity - ?, reserved_quantity = reserved_quantity - ?
                 WHERE stock_level_id = ? AND bucket_number = ? AND reserved_quantity >= ? AND on_hand_quantity >= ?
                """, qty, qty, levelId, bucket, qty, qty) == 1;
    }

    public boolean returnToBucket(long levelId, int bucket, int qty) {
        return jdbc.update("UPDATE stock_buckets SET on_hand_quantity = on_hand_quantity + ? WHERE stock_level_id = ? AND bucket_number = ?",
                qty, levelId, bucket) == 1;
    }

    public record Bucket(int number, int onHand, int reserved) {}

    /** Buckets of a level, locked (admin changes redistribute the free stock over them). */
    public List<Bucket> lockBuckets(long levelId) {
        return jdbc.query("SELECT bucket_number, on_hand_quantity, reserved_quantity FROM stock_buckets WHERE stock_level_id = ? ORDER BY bucket_number FOR UPDATE",
                (rs, i) -> new Bucket(rs.getInt(1), rs.getInt(2), rs.getInt(3)), levelId);
    }

    public void setBucketOnHand(long levelId, int bucket, int onHand) {
        jdbc.update("UPDATE stock_buckets SET on_hand_quantity = ? WHERE stock_level_id = ? AND bucket_number = ?", onHand, levelId, bucket);
    }

    /** Spread {@code onHand} over the buckets: each keeps what it has reserved plus an equal share of the free stock. */
    public static List<Integer> redistribute(List<Bucket> buckets, int onHand) {
        int reserved = buckets.stream().mapToInt(Bucket::reserved).sum();
        int free = Math.max(0, onHand - reserved);
        int n = buckets.size();
        List<Integer> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int share = free / n + (i < free % n ? 1 : 0);
            out.add(buckets.get(i).reserved() + share);
        }
        return out;
    }

    // ---------------------------------------------------------------- journal + reads

    public void movement(long levelId, int change, int onHandAfter, String reason, String note, String reference, Long staffId) {
        if (change == 0) return;
        jdbc.update("""
                INSERT INTO stock_movements (stock_level_id, quantity_change, on_hand_after, reason, note, reference, staff_member_id)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, levelId, change, onHandAfter, reason, note, reference, staffId);
    }

    /** Current state of levels for events: one row per stock level of the given products. */
    public record LevelState(long levelId, long storeId, long productId, Long variantId, String unit, int available, boolean low) {}

    public List<LevelState> states(Collection<Long> productIds) {
        if (productIds.isEmpty()) return List.of();
        return jdbc.query("""
                SELECT l.id, l.store_id, l.product_id, l.variant_id, l.unit, v.available_quantity, v.is_low
                  FROM stock_levels l JOIN stock_availability v ON v.stock_level_id = l.id
                 WHERE l.product_id = ANY (?) ORDER BY l.id
                """,
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("bigint", productIds.toArray())),
                (rs, i) -> new LevelState(rs.getLong(1), rs.getLong(2), rs.getLong(3), (Long) rs.getObject(4), rs.getString(5),
                        rs.getInt(6), rs.getBoolean(7)));
    }

    /** Per-product totals for the admin table. */
    public record ProductTotals(long productId, boolean weighed, int onHand, int reserved, int available, boolean low, long waiting) {}

    public List<ProductTotals> productTotals(String show) {
        String having = switch (show == null ? "" : show) {
            case "out" -> " HAVING sum(available_quantity) <= 0";
            case "low" -> " HAVING sum(available_quantity) > 0 AND bool_or(is_low)";
            default -> "";
        };
        return jdbc.query("""
                SELECT product_id, bool_or(unit = 'gram'), sum(on_hand_quantity), sum(reserved_quantity),
                       sum(available_quantity), bool_or(is_low), max(customers_waiting)
                  FROM stock_availability GROUP BY product_id""" + having + " ORDER BY product_id",
                (rs, i) -> new ProductTotals(rs.getLong(1), rs.getBoolean(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                        rs.getBoolean(6), rs.getLong(7)));
    }
}
