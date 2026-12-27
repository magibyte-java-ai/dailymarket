package com.dailymarket.care.repository;

import com.dailymarket.care.domain.ClaimOverview;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ClaimOverviewRepository extends JpaRepository<ClaimOverview, Long>, JpaSpecificationExecutor<ClaimOverview> {

    List<ClaimOverview> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    /** order_number is citext: compare through a cast (CONVENTIONS "citext lookups"). */
    @Query(value = """
            SELECT * FROM claim_overviews
             WHERE customer_id = :customerId AND order_number = CAST(:orderNumber AS citext)
             ORDER BY created_at DESC, id DESC""", nativeQuery = true)
    List<ClaimOverview> findMineForOrder(long customerId, String orderNumber);

    /** [status, count] over all claims: the admin tab counts. */
    @Query("SELECT o.status, count(o) FROM ClaimOverview o GROUP BY o.status")
    List<Object[]> countByStatus();
}
