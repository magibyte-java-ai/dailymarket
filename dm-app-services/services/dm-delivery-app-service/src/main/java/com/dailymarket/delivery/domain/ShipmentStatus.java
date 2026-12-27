package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Set;

/**
 * shipments.status. The schema has no "assigned" or "canceled" value: driver assignment keeps the status (and adds a
 * tracking event), and a canceled order's shipment is stored as FAILED with a "canceled" tracking event.
 */
public enum ShipmentStatus implements DbEnum {
    CREATED("created"), PACKED("packed"), OUT_FOR_DELIVERY("out_for_delivery"),
    READY_FOR_PICKUP("ready_for_pickup"), DELIVERED("delivered"), FAILED("failed");

    private final String dbValue;

    ShipmentStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public boolean isFinal() {
        return this == DELIVERED;
    }

    /** Allowed next statuses. Pickup orders go packed → ready_for_pickup → delivered (collected). */
    public Set<ShipmentStatus> next(boolean pickup) {
        return switch (this) {
            case CREATED -> pickup ? Set.of(PACKED, READY_FOR_PICKUP, FAILED) : Set.of(PACKED, OUT_FOR_DELIVERY, FAILED);
            case PACKED -> pickup ? Set.of(READY_FOR_PICKUP, FAILED) : Set.of(OUT_FOR_DELIVERY, FAILED);
            case OUT_FOR_DELIVERY -> Set.of(DELIVERED, FAILED);
            case READY_FOR_PICKUP -> Set.of(DELIVERED, FAILED);
            case FAILED -> pickup ? Set.of(READY_FOR_PICKUP) : Set.of(OUT_FOR_DELIVERY);
            case DELIVERED -> Set.of();
        };
    }

    /** Status name in ShipmentUpdatedEvent (pending, assigned, out_for_delivery, ready_for_pickup, delivered, failed, canceled). */
    public String eventStatus() {
        return switch (this) {
            case CREATED, PACKED -> "pending";
            default -> dbValue;
        };
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<ShipmentStatus> {
        public JpaConverter() {
            super(ShipmentStatus.class);
        }
    }
}