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

/** Tracking { number, carrier, driver, collectionCode } of one order. */
@Entity
@Table(name = "shipments")
@Getter
@Setter
@NoArgsConstructor
public class Shipment extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_number", nullable = false, columnDefinition = "citext")
    private String orderNumber;

    @Column(name = "tracking_number", nullable = false, columnDefinition = "citext")
    private String trackingNumber;

    @Column(nullable = false)
    private String carrier = "DailyMarket Fleet";

    @Column(name = "delivery_method_id", nullable = false)
    private Long deliveryMethodId;

    @Column(name = "pickup_store_id")
    private Long pickupStoreId;

    @Column(name = "driver_id")
    private Long driverId;

    @Column(name = "collection_code")
    private String collectionCode;

    @Column(nullable = false)
    private ShipmentStatus status = ShipmentStatus.CREATED;

    @Column(name = "eta_from")
    private OffsetDateTime etaFrom;

    @Column(name = "eta_to")
    private OffsetDateTime etaTo;

    @Column(name = "proof_photo_url")
    private String proofPhotoUrl;

    @Column(name = "delivered_at")
    private OffsetDateTime deliveredAt;

    public boolean isPickup() {
        return pickupStoreId != null;
    }
}