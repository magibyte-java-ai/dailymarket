package com.dailymarket.identity.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;

/** A staff role. The locked role (Owner) always has every permission (see the staff_permissions view). */
@Entity
@Table(name = "roles")
@Getter
@Setter
public class Role extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, updatable = false, columnDefinition = "citext")
    private String code;

    @Column(name = "label", nullable = false, columnDefinition = "citext")
    private String label;

    @Column(name = "is_locked", nullable = false)
    private boolean locked;

    @ManyToMany
    @JoinTable(name = "role_permissions",
            joinColumns = @JoinColumn(name = "role_id"),
            inverseJoinColumns = @JoinColumn(name = "permission_id"))
    private Set<Permission> permissions = new LinkedHashSet<>();

    protected Role() {}

    public Role(String code, String label) {
        this.code = code;
        this.label = label;
    }

    /** Permission codes in catalogue order; a locked role has all of {@code catalogue}. */
    public List<String> permissionCodes(List<Permission> catalogue) {
        return (locked ? catalogue.stream() : permissions.stream())
                .sorted(Comparator.comparing(Permission::getSortOrder))
                .map(Permission::getCode)
                .toList();
    }
}
