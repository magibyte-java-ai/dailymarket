package com.dailymarket.delivery.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.domain.SlotBooking;
import com.dailymarket.delivery.domain.SlotBookingStatus;
import com.dailymarket.delivery.domain.SlotCapacity;
import com.dailymarket.delivery.domain.TimeSlot;
import com.dailymarket.delivery.repository.SlotBookingRepository;
import com.dailymarket.delivery.repository.SlotCapacityRepository;
import com.dailymarket.platform.error.ApiException;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class SlotBookingServiceTest {

    @Mock SlotCapacityRepository capacities;
    @Mock SlotBookingRepository bookings;
    @Mock DeliveryLookup lookup;
    @InjectMocks SlotBookingService service;

    private final LocalDate day = LocalDate.of(2026, 11, 25);
    private final DeliveryMethod scheduled = FeeRulesTest.method("scheduled", "delivery", "14.00", null);
    private final TimeSlot morning = new TimeSlot();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(scheduled, "id", 3L);
        morning.setId(7L);
        morning.setLabel("Morning (9 am \u2013 1 pm)");
        morning.setDeliveryMethodId(3L);
        morning.setActive(true);
    }

    @Test
    void fullSlotIsRefusedWithSlotFull() {
        when(bookings.findByOrderId(10L)).thenReturn(Optional.empty());
        when(lookup.slot(scheduled, morning.getLabel())).thenReturn(Optional.of(morning));
        when(capacities.tryBook(2L, 7L, day)).thenReturn(0);

        assertThatThrownBy(() -> service.book(10L, 2L, scheduled, day, morning.getLabel()))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("SLOT_FULL");
        verify(capacities).ensureRow(2L, 7L, day);
        verify(bookings, never()).save(any());
    }

    @Test
    void bookingTakesOnePlaceAndConfirms() {
        SlotCapacity cap = new SlotCapacity();
        ReflectionTestUtils.setField(cap, "id", 99L);
        when(bookings.findByOrderId(10L)).thenReturn(Optional.empty());
        when(lookup.slot(scheduled, morning.getLabel())).thenReturn(Optional.of(morning));
        when(capacities.tryBook(2L, 7L, day)).thenReturn(1);
        when(capacities.findByZoneIdAndTimeSlotIdAndDeliveryDate(2L, 7L, day)).thenReturn(Optional.of(cap));
        when(bookings.save(any())).thenAnswer(i -> i.getArgument(0));

        SlotBooking b = service.book(10L, 2L, scheduled, day, morning.getLabel());

        assertThat(b.getStatus()).isEqualTo(SlotBookingStatus.CONFIRMED);
        assertThat(b.getSlotCapacityId()).isEqualTo(99L);
    }

    @Test
    void redeliveredEventDoesNotBookTwice() {
        SlotBooking existing = new SlotBooking();
        existing.setStatus(SlotBookingStatus.CONFIRMED);
        when(bookings.findByOrderId(10L)).thenReturn(Optional.of(existing));

        assertThat(service.book(10L, 2L, scheduled, day, morning.getLabel())).isSameAs(existing);
        verify(capacities, never()).tryBook(any(), any(), any());
    }

    @Test
    void releaseGivesThePlaceBackOnce() {
        SlotBooking existing = new SlotBooking();
        existing.setStatus(SlotBookingStatus.CONFIRMED);
        existing.setSlotCapacityId(99L);
        when(bookings.findByOrderId(10L)).thenReturn(Optional.of(existing));

        assertThat(service.release(10L)).isTrue();
        assertThat(existing.getStatus()).isEqualTo(SlotBookingStatus.RELEASED);
        assertThat(service.release(10L)).isFalse();
        verify(capacities).release(99L);
    }
}