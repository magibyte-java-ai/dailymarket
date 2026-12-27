package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The single row of delivery_settings (id = 1). */
@Entity
@Table(name = "delivery_settings")
@Getter
@Setter
@NoArgsConstructor
public class DeliverySettings extends AuditedEntity {

    public static final short ID = 1;

    @Id
    private Short id;

    @Column(nullable = false)
    private String timezone;

    @Column(name = "booking_window_days", nullable = false)
    private Short bookingWindowDays;

    @Column(name = "order_cutoff_hour", nullable = false)
    private Short orderCutoffHour;

    @Column(name = "express_cutoff_hour", nullable = false)
    private Short expressCutoffHour;

    @Column(name = "special_days_ahead", nullable = false)
    private Short specialDaysAhead;
}