package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderFulfillment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderFulfillmentRepository extends JpaRepository<OrderFulfillment, Long> {
}
