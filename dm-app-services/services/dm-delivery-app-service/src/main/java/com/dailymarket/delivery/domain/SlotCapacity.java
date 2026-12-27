package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Capacity of a slot in a zone on a day. booked_count is a hot counter: it is only changed with atomic SQL
 * (see SlotCapacityRepository), never read-modify-write through this entity.
 */
@Entity
@Table(name = "slot_capacities")
@Getter
@NoArgsConstructor
public class SlotCapacity extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "zone_id", nullable = false)
    private Long zoneId;

    @Column(name = "time_slot_id", nullable = false)
    private Long timeSlotId;

    @Column(name = "delivery_date", nullable = false)
    private LocalDate deliveryDate;

    @Column(nullable = false)
    private Integer capacity;

    @Column(name = "booked_count", nullable = false, insertable = false, updatable = false)
    private Integer bookedCount;

    public boolean isFull() {
        return bookedCount != null && bookedCount >= capacity;
    }
}