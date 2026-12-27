package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** order_item_options (append-only): the cut and add-ons as purchased. */
@Entity
@Table(name = "order_item_options")
@Getter
@Setter
@NoArgsConstructor
public class OrderItemOption extends CreatedAtEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_item_id", nullable = false)
    private Long orderItemId;

    @Column(name = "option_group_code", nullable = false, columnDefinition = "citext")
    private String groupCode;

    @Column(name = "option_choice_code", nullable = false, columnDefinition = "citext")
    private String choiceCode;

    @Column(name = "option_name", nullable = false)
    private String name;

    @Column(name = "price", nullable = false, precision = 12, scale = 2)
    private BigDecimal price = BigDecimal.ZERO;
}
