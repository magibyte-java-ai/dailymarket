package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderItem;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    List<OrderItem> findByOrderIdOrderByLineNumber(Long orderId);

    /** The first line of each order (My Orders: firstItem). */
    List<OrderItem> findByOrderIdInAndLineNumber(Collection<Long> orderIds, Short lineNumber);
}