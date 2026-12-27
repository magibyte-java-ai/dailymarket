package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.TimeSlot;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface TimeSlotRepository extends JpaRepository<TimeSlot, Long> {

    List<TimeSlot> findByDeliveryMethodIdAndActiveTrueOrderBySortOrderAsc(Long methodId);

    List<TimeSlot> findByDeliveryMethodIdOrderBySortOrderAsc(Long methodId);

    Optional<TimeSlot> findByDeliveryMethodIdAndLabel(Long methodId, String label);

    /** Admin › Delivery "orders per slot" applies to every slot of every method. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE time_slots SET default_capacity = :capacity", nativeQuery = true)
    int setDefaultCapacity(int capacity);
}