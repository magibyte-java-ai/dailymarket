package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderNote;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderNoteRepository extends JpaRepository<OrderNote, Long> {

    List<OrderNote> findByOrderIdOrderByCreatedAtAscIdAsc(Long orderId);
}
