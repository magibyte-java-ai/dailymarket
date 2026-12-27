package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.Shipment;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    @Query(value = "SELECT * FROM shipments WHERE order_number = CAST(:orderNumber AS citext)", nativeQuery = true)
    Optional<Shipment> findByOrderNumber(String orderNumber);

    Optional<Shipment> findByOrderId(Long orderId);
}