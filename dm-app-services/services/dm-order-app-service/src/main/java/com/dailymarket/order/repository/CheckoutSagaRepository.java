package com.dailymarket.order.repository;

import com.dailymarket.order.domain.CheckoutSaga;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckoutSagaRepository extends JpaRepository<CheckoutSaga, Long> {

    Optional<CheckoutSaga> findByOrderId(Long orderId);
}
