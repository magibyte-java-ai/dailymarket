package com.dailymarket.catalog.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** The option library (Cutting Type, Packaging, Sauces…). */
@Entity
@Table(name = "option_groups")
@Getter
@Setter
public class OptionGroup extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "citext")
    private String code;

    @Column(nullable = false)
    private String name;

    /** single | multi */
    @Column(name = "selection_type", nullable = false)
    private String selectionType;

    @Column(name = "is_cut", nullable = false)
    private boolean cut;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @OneToMany(mappedBy = "group", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    private List<OptionChoice> choices = new ArrayList<>();
}
