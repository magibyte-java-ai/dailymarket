package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One order's place in a slot (audit trail of the slot_capacities counter). */
@Entity
@Table(name = "slot_bookings")
@Getter
@Setter
@NoArgsConstructor
public class SlotBooking extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slot_capacity_id", nullable = false)
    private Long slotCapacityId;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(nullable = false)
    private SlotBookingStatus status;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;
}