package com.dailymarket.care.repository;

import com.dailymarket.care.domain.ClaimItem;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimItemRepository extends JpaRepository<ClaimItem, Long> {

    List<ClaimItem> findByClaimIdInOrderByLineNumberAsc(Collection<Long> claimIds);

    /** [line_number, quantity] already reported per order line in this order's claims that weren't rejected. */
    @Query(value = """
            SELECT i.line_number, sum(i.quantity)
              FROM claim_items i
              JOIN claims c ON c.id = i.claim_id
              LEFT JOIN claim_resolutions r ON r.claim_id = c.id
             WHERE c.order_id = :orderId AND (r.decision IS NULL OR r.decision <> 'rejected')
             GROUP BY i.line_number""", nativeQuery = true)
    List<Object[]> reportedQuantities(long orderId);
}
