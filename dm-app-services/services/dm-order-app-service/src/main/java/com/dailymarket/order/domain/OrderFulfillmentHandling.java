package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** order_fulfillment_handling: special-delivery requests (clean, ice, call, gift). */
@Entity
@Table(name = "order_fulfillment_handling")
@IdClass(OrderFulfillmentHandling.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class OrderFulfillmentHandling extends CreatedAtEntity {

    @Id
    @Column(name = "order_id")
    private Long orderId;

    @Id
    @Column(name = "handling_code", columnDefinition = "citext")
    private String handlingCode;

    public OrderFulfillmentHandling(Long orderId, String handlingCode) {
        this.orderId = orderId;
        this.handlingCode = handlingCode;
    }

    @lombok.EqualsAndHashCode
    @NoArgsConstructor
    public static class Key implements Serializable {
        private Long orderId;
        private String handlingCode;
    }
}
