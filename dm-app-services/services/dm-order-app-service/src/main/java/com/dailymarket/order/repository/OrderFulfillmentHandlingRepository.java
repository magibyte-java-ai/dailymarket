package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderFulfillmentHandling;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderFulfillmentHandlingRepository extends JpaRepository<OrderFulfillmentHandling, OrderFulfillmentHandling.Key> {

    List<OrderFulfillmentHandling> findByOrderId(Long orderId);
}
