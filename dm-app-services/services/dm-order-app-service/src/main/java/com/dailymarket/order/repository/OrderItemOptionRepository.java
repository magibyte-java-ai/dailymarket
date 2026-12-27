package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderItemOption;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemOptionRepository extends JpaRepository<OrderItemOption, Long> {

    List<OrderItemOption> findByOrderItemIdInOrderById(Collection<Long> orderItemIds);
}
