package com.dailymarket.delivery.service;

import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.domain.SlotBooking;
import com.dailymarket.delivery.domain.SlotBookingStatus;
import com.dailymarket.delivery.domain.SlotCapacity;
import com.dailymarket.delivery.domain.TimeSlot;
import com.dailymarket.delivery.repository.SlotBookingRepository;
import com.dailymarket.delivery.repository.SlotCapacityRepository;
import com.dailymarket.platform.error.ApiException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Slot booking with the slot_capacities hot counter: one atomic
 * {@code UPDATE … SET booked_count = booked_count + 1 WHERE booked_count < capacity}; 0 rows = SLOT_FULL.
 * slot_bookings is the audit trail (order_id is unique, so a redelivered event can't book twice).
 */
@Service
public class SlotBookingService {

    private final SlotCapacityRepository capacities;
    private final SlotBookingRepository bookings;
    private final DeliveryLookup lookup;

    public SlotBookingService(SlotCapacityRepository capacities, SlotBookingRepository bookings, DeliveryLookup lookup) {
        this.capacities = capacities;
        this.bookings = bookings;
        this.lookup = lookup;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public SlotBooking book(long orderId, long zoneId, DeliveryMethod method, LocalDate date, String slotCode) {
        Optional<SlotBooking> existing = bookings.findByOrderId(orderId);
        if (existing.isPresent() && existing.get().getStatus() != SlotBookingStatus.RELEASED) {
            return existing.get();                       // already booked (redelivery)
        }
        TimeSlot slot = lookup.slot(method, slotCode).filter(TimeSlot::isActive)
                .orElseThrow(() -> ApiException.businessRule("SLOT_UNKNOWN", "Unknown time slot " + slotCode));
        capacities.ensureRow(zoneId, slot.getId(), date);
        if (capacities.tryBook(zoneId, slot.getId(), date) == 0) {
            throw ApiException.businessRule("SLOT_FULL", "Choose an available time slot for " + method.getName() + ".");
        }
        SlotCapacity capacity = capacities.findByZoneIdAndTimeSlotIdAndDeliveryDate(zoneId, slot.getId(), date).orElseThrow();
        SlotBooking booking = existing.orElseGet(SlotBooking::new);
        booking.setOrderId(orderId);
        booking.setSlotCapacityId(capacity.getId());
        booking.setStatus(SlotBookingStatus.CONFIRMED);   // the order is placed, so the hold is confirmed straight away
        booking.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC));
        return bookings.save(booking);
    }

    /** Gives the place back (order canceled). No-op when there is no active booking. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean release(long orderId) {
        return bookings.findByOrderId(orderId)
                .filter(b -> b.getStatus() != SlotBookingStatus.RELEASED)
                .map(b -> {
                    capacities.release(b.getSlotCapacityId());
                    b.setStatus(SlotBookingStatus.RELEASED);
                    return true;
                }).orElse(false);
    }
}