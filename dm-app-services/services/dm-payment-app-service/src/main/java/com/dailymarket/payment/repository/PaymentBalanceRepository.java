package com.dailymarket.payment.repository;

import com.dailymarket.payment.domain.PaymentBalance;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentBalanceRepository extends JpaRepository<PaymentBalance, Long> {

    Optional<PaymentBalance> findByOrderId(Long orderId);
}
