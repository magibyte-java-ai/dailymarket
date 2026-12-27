package com.dailymarket.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** View product_option_prices: the option choices a product offers, with this product's price. */
@Entity
@Immutable
@Table(name = "product_option_prices")
@IdClass(ProductOptionPrice.Key.class)
@Getter
public class ProductOptionPrice {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Id
    @Column(name = "group_code", columnDefinition = "citext")
    private String groupCode;

    @Id
    @Column(name = "choice_code", columnDefinition = "citext")
    private String choiceCode;

    @Column(name = "group_name")
    private String groupName;

    @Column(name = "selection_type")
    private String selectionType;

    @Column(name = "is_cut")
    private boolean cut;

    @Column(name = "choice_name")
    private String choiceName;

    private BigDecimal price;

    @Column(name = "group_sort")
    private int groupSort;

    @Column(name = "choice_sort")
    private int choiceSort;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private Long productId;
        private String groupCode;
        private String choiceCode;
    }
}
