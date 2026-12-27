package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderAdjustment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderAdjustmentRepository extends JpaRepository<OrderAdjustment, Long> {

    List<OrderAdjustment> findByOrderIdOrderByCreatedAtAscIdAsc(Long orderId);
}
