package com.dailymarket.payment.repository;

import com.dailymarket.payment.domain.PaymentIntent;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PaymentIntentRepository extends JpaRepository<PaymentIntent, Long> {

    @Query("select p from PaymentIntent p where lower(p.orderNumber) = lower(:orderNumber)")
    Optional<PaymentIntent> findByOrderNumber(String orderNumber);

    Optional<PaymentIntent> findByOrderId(Long orderId);

    Optional<PaymentIntent> findByGatewayTransactionId(String gatewayTransactionId);

    /** Serialises money movements per payment (the ledger trigger also locks the intent row). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentIntent p where lower(p.orderNumber) = lower(:orderNumber)")
    Optional<PaymentIntent> lockByOrderNumber(String orderNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentIntent p where p.orderId = :orderId")
    Optional<PaymentIntent> lockByOrderId(Long orderId);
}
