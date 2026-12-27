package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderSummaryView;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderSummaryRepository extends JpaRepository<OrderSummaryView, Long> {

    Page<OrderSummaryView> findByCustomerId(Long customerId, Pageable pageable);

    Page<OrderSummaryView> findByCustomerIdAndCustomerStatus(Long customerId, String customerStatus, Pageable pageable);

    /** [customerStatus, count] per status (My Orders tab counters). */
    @Query("select s.customerStatus, count(s) from OrderSummaryView s where s.customerId = :customerId group by s.customerStatus")
    List<Object[]> countByCustomerStatus(@Param("customerId") Long customerId);
}