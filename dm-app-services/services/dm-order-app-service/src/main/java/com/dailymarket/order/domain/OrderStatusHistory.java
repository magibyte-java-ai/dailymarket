package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** order_status_history (append-only, partitioned by month; PK (id, created_at), id mapped as the @Id). */
@Entity
@Table(name = "order_status_history")
@Getter
@Setter
@NoArgsConstructor
public class OrderStatusHistory extends CreatedAtEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "from_status")
    private OrderStatus fromStatus;

    @Column(name = "to_status", nullable = false)
    private OrderStatus toStatus;

    @Column(name = "actor_type", nullable = false)
    private ActorType actorType;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "actor_name")
    private String actorName;

    @Column(name = "note")
    private String note;

    public static OrderStatusHistory of(Long orderId, OrderStatus from, OrderStatus to, Actor actor, String note) {
        OrderStatusHistory h = new OrderStatusHistory();
        h.orderId = orderId;
        h.fromStatus = from;
        h.toStatus = to;
        h.actorType = actor.type();
        h.actorId = actor.id();
        h.actorName = actor.name();
        h.note = note;
        return h;
    }
}
