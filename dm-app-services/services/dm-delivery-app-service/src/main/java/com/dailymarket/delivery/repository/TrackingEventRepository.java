package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.TrackingEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrackingEventRepository extends JpaRepository<TrackingEvent, Long> {

    List<TrackingEvent> findByShipmentIdOrderByCreatedAtDesc(Long shipmentId);
}