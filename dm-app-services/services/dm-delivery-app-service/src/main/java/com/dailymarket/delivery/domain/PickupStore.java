package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A self-pickup store. The point column (location) is only used for "nearest store", not mapped. */
@Entity
@Table(name = "pickup_stores")
@Getter
@Setter
@NoArgsConstructor
public class PickupStore extends AuditedEntity {

    private static final Pattern POSTCODE = Pattern.compile("\\b(\\d{5})\\b");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "citext")
    private String code;

    @Column(name = "inventory_store_id")
    private Long inventoryStoreId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String address;

    @Column(name = "opening_hours", nullable = false)
    private String openingHours;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** The store's postcode, taken from its address (pickup slots are counted in the store's zone). */
    public Optional<String> postcode() {
        Matcher m = POSTCODE.matcher(address == null ? "" : address);
        return m.find() ? Optional.of(m.group(1)) : Optional.empty();
    }
}
