package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Shipment timeline (append-only, monthly partitions; PK (id, created_at), id mapped as the @Id). */
@Entity
@Table(name = "tracking_events")
@Getter
@NoArgsConstructor
public class TrackingEvent extends CreatedAtEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shipment_id", nullable = false)
    private Long shipmentId;

    @Column(nullable = false)
    private String status;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String description;

    public TrackingEvent(Long shipmentId, String status, String title, String description) {
        this.shipmentId = shipmentId;
        this.status = status;
        this.title = title;
        this.description = description;
    }
}