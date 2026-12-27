package com.dailymarket.order.repository;

import com.dailymarket.order.domain.Order;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long> {

    /** order_number is citext: equality is case-insensitive in the database. */
    Optional<Order> findByOrderNumber(String orderNumber);

    /** Row lock for state changes, so a consumer and a staff member can't move the same order at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.orderNumber = :n")
    Optional<Order> lockByOrderNumber(@Param("n") String orderNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> lockById(@Param("id") Long id);

    Optional<Order> findByIdempotencyKey(String idempotencyKey);

    long countByCustomerId(Long customerId);

    /** [customerId, orders, spent (final or checkout totals, canceled left out), last order at] per customer. */
    @Query("""
            select o.customerId, count(o),
                   sum(case when o.status <> com.dailymarket.order.domain.OrderStatus.CANCELED
                            then coalesce(o.finalAmount, o.totalAmount) else 0 end),
                   max(o.createdAt)
              from Order o where o.customerId in :ids group by o.customerId
            """)
    java.util.List<Object[]> statsByCustomer(@Param("ids") java.util.Collection<Long> ids);
}
