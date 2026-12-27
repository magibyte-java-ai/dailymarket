package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderItemDetailView;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemDetailRepository extends JpaRepository<OrderItemDetailView, Long> {

    List<OrderItemDetailView> findByOrderIdOrderByLineNumber(Long orderId);
}
