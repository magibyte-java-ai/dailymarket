package com.dailymarket.payment.repository;

import com.dailymarket.payment.domain.ReferenceType;
import com.dailymarket.payment.domain.Refund;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefundRepository extends JpaRepository<Refund, Long> {

    List<Refund> findByPaymentIntentIdOrderByCreatedAtAscIdAsc(Long paymentIntentId);

    Optional<Refund> findByReferenceTypeAndReferenceId(ReferenceType referenceType, String referenceId);

    /** Everything refunded (or being refunded) on a payment; failed refunds don't count. */
    @Query("select coalesce(sum(r.amount), 0) from Refund r where r.paymentIntentId = :intentId and r.status <> com.dailymarket.payment.domain.RefundStatus.FAILED")
    BigDecimal totalForIntent(@Param("intentId") Long intentId);

    /** [orderId, refunded] per order (dm-order-app-service reports). */
    @Query("""
            select p.orderId, sum(r.amount) from Refund r, PaymentIntent p
             where r.paymentIntentId = p.id and p.orderId in :orderIds and r.status <> com.dailymarket.payment.domain.RefundStatus.FAILED
             group by p.orderId
            """)
    List<Object[]> totalsByOrder(@Param("orderIds") Collection<Long> orderIds);
}