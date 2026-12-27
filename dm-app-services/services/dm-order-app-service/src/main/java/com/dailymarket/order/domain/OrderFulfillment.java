package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** order_fulfillments (1:1 with orders): delivery or pickup as chosen at checkout. */
@Entity
@Table(name = "order_fulfillments")
@Getter
@Setter
@NoArgsConstructor
public class OrderFulfillment extends AuditedEntity {

    @Id
    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "fulfillment_type", nullable = false)
    private String fulfillmentType;          // delivery | pickup

    @Column(name = "delivery_method", nullable = false)
    private String deliveryMethod;           // standard | express | scheduled | special | pickup

    @Column(name = "zone_code")
    private String zoneCode;

    @Column(name = "delivery_date")
    private LocalDate deliveryDate;

    @Column(name = "slot_label")
    private String slotLabel;

    @Column(name = "recipient_name")
    private String recipientName;

    @Column(name = "recipient_phone")
    private String recipientPhone;

    @Column(name = "address_line1")
    private String addressLine1;

    @Column(name = "address_line2")
    private String addressLine2;

    @Column(name = "city")
    private String city;

    @Column(name = "state")
    private String state;

    @Column(name = "postcode", columnDefinition = "bpchar(5)")
    private String postcode;

    @Column(name = "delivery_notes")
    private String deliveryNotes;

    @Column(name = "pickup_store_code", columnDefinition = "citext")
    private String pickupStoreCode;

    @Column(name = "shipment_id")
    private Long shipmentId;

    public boolean isPickup() {
        return "pickup".equals(fulfillmentType);
    }
}
