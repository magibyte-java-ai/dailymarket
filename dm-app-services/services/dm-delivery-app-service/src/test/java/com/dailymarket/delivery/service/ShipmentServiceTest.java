package com.dailymarket.delivery.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.domain.PickupStore;
import com.dailymarket.delivery.domain.Shipment;
import com.dailymarket.delivery.domain.ShipmentStatus;
import com.dailymarket.delivery.domain.TimeSlot;
import com.dailymarket.delivery.mapper.DeliveryMapper;
import com.dailymarket.delivery.repository.DeliveryMethodRepository;
import com.dailymarket.delivery.repository.DriverRepository;
import com.dailymarket.delivery.repository.PickupStoreRepository;
import com.dailymarket.delivery.repository.ShipmentRepository;
import com.dailymarket.delivery.repository.TrackingEventRepository;
import com.dailymarket.platform.events.DeliveryEvents.ShipmentUpdatedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.OrderEvents;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ShipmentServiceTest {

    @Mock ShipmentRepository shipments;
    @Mock TrackingEventRepository events;
    @Mock DeliveryMethodRepository methods;
    @Mock PickupStoreRepository stores;
    @Mock DriverRepository drivers;
    @Mock SlotBookingService slots;
    @Mock DeliveryLookup lookup;
    @Mock OutboxPublisher outbox;
    @Mock AdminAudit audit;
    @Mock DeliveryMapper mapper;

    ShipmentService service;
    final DeliveryMethod pickup = FeeRulesTest.method("pickup", "collect", "0", null);
    final PickupStore ara = new PickupStore();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-23T02:00:00Z"), ZoneOffset.UTC);
        service = new ShipmentService(shipments, events, methods, stores, drivers, slots, lookup, outbox, audit, mapper, clock);
        ReflectionTestUtils.setField(pickup, "id", 5L);
        ara.setId(2L);
        ara.setName("DailyMart Ara Damansara");
        ara.setAddress("D-G-08, 10 Ara Damansara, 47301 Petaling Jaya");
    }

    @Test
    void trackingNumbers() {
        assertThat(ShipmentService.trackingNumber("DM-888801", 1L, false)).isEqualTo("DMX00888801");
        assertThat(ShipmentService.trackingNumber("DM-888803", 3L, true)).isEqualTo("DMP00888803");
        assertThat(ShipmentService.collectionCode()).matches("^[A-Z2-9]{4}$");
    }

    @Test
    void orderPlacedForPickupBooksTheSlotAndCreatesAShipment() {
        TimeSlot slot = new TimeSlot();
        slot.setStartsAt(LocalTime.of(10, 0));
        slot.setEndsAt(LocalTime.of(12, 0));
        var f = new OrderEvents.Fulfilment("pickup", "pickup", LocalDate.of(2026, 11, 24), "10am \u2013 12pm", 3L, 2L, null);
        var e = new OrderEvents.OrderCreatedEvent(77L, UUID.randomUUID(), "DM-888877", 1L, "c-1", "cod", null, null, f, List.of(), Instant.now());
        when(shipments.findByOrderId(77L)).thenReturn(Optional.empty());
        when(methods.findByCode("pickup")).thenReturn(Optional.of(pickup));
        when(stores.findById(2L)).thenReturn(Optional.of(ara));
        when(lookup.timezone()).thenReturn(ZoneId.of("Asia/Kuala_Lumpur"));
        when(lookup.slot(pickup, "10am \u2013 12pm")).thenReturn(Optional.of(slot));
        when(shipments.save(any())).thenAnswer(i -> {
            Shipment s = i.getArgument(0);
            s.setId(500L);
            return s;
        });

        Shipment s = service.onOrderPlaced(e);

        verify(slots).book(77L, 3L, pickup, LocalDate.of(2026, 11, 24), "10am \u2013 12pm");
        assertThat(s.getTrackingNumber()).isEqualTo("DMP00888877");
        assertThat(s.getPickupStoreId()).isEqualTo(2L);
        assertThat(s.getCollectionCode()).hasSize(4);
        assertThat(s.getEtaFrom().toLocalTime()).isEqualTo(LocalTime.of(10, 0));
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("shipment"), eq(77L), eq(EventTypes.SHIPMENT_UPDATED), payload.capture());
        assertThat(((ShipmentUpdatedEvent) payload.getValue()).status()).isEqualTo("pending");
    }

    @Test
    void orderCanceledReleasesTheSlotAndCancelsTheShipment() {
        Shipment s = new Shipment();
        s.setId(9L);
        s.setOrderId(77L);
        s.setStatus(ShipmentStatus.PACKED);
        when(shipments.findByOrderId(77L)).thenReturn(Optional.of(s));

        service.onOrderCanceled(new OrderEvents.OrderCanceledEvent(77L, "DM-888877", 1L, "Ordered by mistake", "fpx", 0, null, null, Instant.now()));

        verify(slots).release(77L);
        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.FAILED);
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(anyString(), any(), eq(EventTypes.SHIPMENT_UPDATED), payload.capture());
        assertThat(((ShipmentUpdatedEvent) payload.getValue()).status()).isEqualTo("canceled");
    }

    @Test
    void packedPickupOrderBecomesReadyForPickup() {
        Shipment s = new Shipment();
        s.setId(9L);
        s.setOrderId(77L);
        s.setPickupStoreId(2L);
        s.setCollectionCode("K7Q2");
        when(shipments.findByOrderId(77L)).thenReturn(Optional.of(s));

        service.onOrderStatusChanged(new OrderEvents.OrderStatusChangedEvent(77L, "DM-888877", 1L, "confirmed", "packed", "staff", 3L, null, Instant.now()));

        assertThat(s.getStatus()).isEqualTo(ShipmentStatus.READY_FOR_PICKUP);
    }
}