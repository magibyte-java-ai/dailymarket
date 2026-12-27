package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Holidays and closures: no deliveries or pickups that day. */
@Entity
@Table(name = "blackout_dates")
@Getter
@Setter
@NoArgsConstructor
public class BlackoutDate extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "blackout_date", nullable = false)
    private LocalDate blackoutDate;

    @Column(name = "blackout_type", nullable = false)
    private BlackoutType blackoutType;

    @Column(nullable = false)
    private String reason;

    public BlackoutDate(LocalDate date, BlackoutType type, String reason) {
        this.blackoutDate = date;
        this.blackoutType = type;
        this.reason = reason;
    }
}