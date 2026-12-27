package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.SlotBooking;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SlotBookingRepository extends JpaRepository<SlotBooking, Long> {

    Optional<SlotBooking> findByOrderId(Long orderId);
}