package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderDiscount;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderDiscountRepository extends JpaRepository<OrderDiscount, Long> {

    List<OrderDiscount> findByOrderIdOrderById(Long orderId);
}
