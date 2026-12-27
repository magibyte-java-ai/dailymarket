package com.dailymarket.order.repository;

import com.dailymarket.order.domain.EinvoiceRequest;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EinvoiceRequestRepository extends JpaRepository<EinvoiceRequest, Long> {

    Optional<EinvoiceRequest> findByOrderId(Long orderId);

    /** Requested e-Invoices of delivered orders, oldest first (MyInvois submission job). */
    @Query(value = """
            SELECT e.* FROM einvoice_requests e JOIN orders o ON o.id = e.order_id
             WHERE e.status = 'requested' AND o.status = 'delivered' AND e.attempts < :maxAttempts
             ORDER BY e.created_at LIMIT :limit
            """, nativeQuery = true)
    List<EinvoiceRequest> findReadyToSubmit(@Param("maxAttempts") int maxAttempts, @Param("limit") int limit);

    List<EinvoiceRequest> findTop50ByStatusOrderByUpdatedAtAsc(String status);
}