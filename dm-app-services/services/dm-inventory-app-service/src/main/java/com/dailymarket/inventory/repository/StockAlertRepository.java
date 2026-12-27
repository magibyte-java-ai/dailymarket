package com.dailymarket.inventory.repository;

import com.dailymarket.inventory.domain.StockAlert;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StockAlertRepository extends JpaRepository<StockAlert, Long> {

    Optional<StockAlert> findByCustomerIdAndProductId(Long customerId, Long productId);

    /** Subscribers still waiting for this product, locked (SKIP LOCKED: concurrent restocks never double-send). */
    @Query(value = """
            SELECT * FROM stock_alerts WHERE product_id = :productId AND notified_at IS NULL
             ORDER BY id FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<StockAlert> lockWaiting(Long productId);
}
