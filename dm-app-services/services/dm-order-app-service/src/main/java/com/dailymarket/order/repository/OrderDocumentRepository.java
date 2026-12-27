package com.dailymarket.order.repository;

import com.dailymarket.order.domain.OrderDocument;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderDocumentRepository extends JpaRepository<OrderDocument, Long> {

    Optional<OrderDocument> findByOrderIdAndDocumentType(Long orderId, String documentType);
}
