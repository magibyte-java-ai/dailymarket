package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Searchable place names for GET /locations. */
@Entity
@Table(name = "locations")
@Getter
@NoArgsConstructor
public class Location extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String area;

    @Column(nullable = false, columnDefinition = "bpchar(5)")
    private String postcode;

    @Column(name = "is_popular", nullable = false)
    private boolean popular;
}