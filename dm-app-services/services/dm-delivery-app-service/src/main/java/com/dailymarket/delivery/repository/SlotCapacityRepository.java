package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.SlotCapacity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** slot_capacities.booked_count is only changed here, with atomic single-row SQL (no read-modify-write). */
public interface SlotCapacityRepository extends JpaRepository<SlotCapacity, Long> {

    List<SlotCapacity> findByZoneIdAndDeliveryDateBetween(Long zoneId, LocalDate from, LocalDate to);

    List<SlotCapacity> findByZoneIdAndDeliveryDate(Long zoneId, LocalDate date);

    Optional<SlotCapacity> findByZoneIdAndTimeSlotIdAndDeliveryDate(Long zoneId, Long timeSlotId, LocalDate date);

    /** Creates the day's capacity row from the slot's default capacity (no-op if it exists). */
    @Modifying
    @Query(value = """
            INSERT INTO slot_capacities (zone_id, time_slot_id, delivery_date, capacity)
            SELECT :zoneId, t.id, :date, t.default_capacity FROM time_slots t WHERE t.id = :timeSlotId
            ON CONFLICT (zone_id, time_slot_id, delivery_date) DO NOTHING
            """, nativeQuery = true)
    int ensureRow(Long zoneId, Long timeSlotId, LocalDate date);

    /** Takes one place; 0 rows = SLOT_FULL. */
    @Modifying
    @Query(value = """
            UPDATE slot_capacities SET booked_count = booked_count + 1
             WHERE zone_id = :zoneId AND time_slot_id = :timeSlotId AND delivery_date = :date
               AND booked_count < capacity
            """, nativeQuery = true)
    int tryBook(Long zoneId, Long timeSlotId, LocalDate date);

    /** Gives a place back. */
    @Modifying
    @Query(value = "UPDATE slot_capacities SET booked_count = booked_count - 1 WHERE id = :id AND booked_count > 0",
            nativeQuery = true)
    int release(Long id);

    /** Admin › Delivery "orders per slot": future days take the new capacity, never below what is already booked. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE slot_capacities SET capacity = GREATEST(:capacity, booked_count) WHERE delivery_date >= :from",
            nativeQuery = true)
    int resizeFrom(LocalDate from, int capacity);
}