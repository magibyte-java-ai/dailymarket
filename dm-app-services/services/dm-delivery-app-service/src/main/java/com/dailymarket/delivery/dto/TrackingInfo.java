package com.dailymarket.delivery.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.Builder;

/**
 * TrackingInfo (prototype views/tracking.js). {@code details} is {@link PickupDetails} for pickup orders and
 * {@link DeliveryDetails} otherwise. {@code live} is null: driver GPS is not served yet.
 */
@Builder
public record TrackingInfo(
        String orderId, String status, String statusLabel, String fulfilmentType, Estimate estimate, List<Step> steps,
        Tracking tracking, Live live, List<Event> events, boolean canCancel, Help help, Payment payment,
        BigDecimal total, Integer itemCount, Object details) {

    /** Canceled and delivered orders have no date/window (left out, like the prototype). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Estimate(String title, String text, LocalDate date, String window) {}

    public record Step(String id, String label, boolean done, boolean current, OffsetDateTime at) {}

    public record DriverView(String id, String name, String phone, String vehicle, String photo) {}

    public record Tracking(String number, String carrier, DriverView driver, String collectionCode) {}

    public record Live(double progress, double distanceKm, int etaMinutes, OffsetDateTime updatedAt) {}

    public record Event(String status, String title, String text, OffsetDateTime at) {}

    public record Help(String whatsapp, String phone) {}

    public record Payment(String status, String method) {}

    /** Pickup panel: Store (name, address, hours), Name, pickup date and time. */
    public record PickupDetails(PickupStoresResponse.StoreView store, String name, LocalDate date, String slot) {}

    public record DeliveryDetails(String address, String recipient, String method, String zone) {}
}