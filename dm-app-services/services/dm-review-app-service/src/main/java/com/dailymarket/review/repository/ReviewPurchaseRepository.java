package com.dailymarket.review.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** review_purchases (V3): delivered (customer, product) pairs, i.e. who may show "Verified purchase". */
@Repository
public class ReviewPurchaseRepository {

    private final JdbcTemplate jdbc;

    public ReviewPurchaseRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Idempotent: the first delivered order of a product is kept. Returns the rows inserted. */
    public int recordDelivered(Long customerId, List<Long> productIds, Long orderId, Instant deliveredAt) {
        int n = 0;
        Timestamp at = Timestamp.from(deliveredAt == null ? Instant.now() : deliveredAt);
        for (Long productId : productIds.stream().distinct().toList()) {
            n += jdbc.update("""
                    INSERT INTO review_purchases (customer_id, product_id, order_id, delivered_at)
                    VALUES (?, ?, ?, ?) ON CONFLICT (customer_id, product_id) DO NOTHING""",
                    customerId, productId, orderId, at);
        }
        return n;
    }

    /** The delivered order that makes this customer a verified buyer of the product, if any. */
    public Optional<Long> orderFor(Long customerId, Long productId) {
        return jdbc.query("SELECT order_id FROM review_purchases WHERE customer_id = ? AND product_id = ?",
                (rs, i) -> rs.getLong(1), customerId, productId).stream().findFirst();
    }
}
