package com.dailymarket.identity.service;

import com.dailymarket.identity.domain.Permission;
import com.dailymarket.identity.domain.Role;
import com.dailymarket.identity.dto.AdminDtos.PermissionView;
import com.dailymarket.identity.dto.AdminDtos.RoleSaveRequest;
import com.dailymarket.identity.dto.AdminDtos.RoleView;
import com.dailymarket.identity.dto.AdminDtos.RolesView;
import com.dailymarket.identity.repository.PermissionRepository;
import com.dailymarket.identity.repository.RoleRepository;
import com.dailymarket.identity.repository.StaffRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.IdentityEvents.RoleUpdatedEvent;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.text.Normalizer;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** admin.roles.*: roles and their permissions. The locked Owner role can't be changed or deleted. */
@Service
public class RoleService {

    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final StaffRepository staff;
    private final OutboxPublisher outbox;
    private final AdminAudit audit;

    public RoleService(RoleRepository roles, PermissionRepository permissions, StaffRepository staff,
                       OutboxPublisher outbox, AdminAudit audit) {
        this.roles = roles;
        this.permissions = permissions;
        this.staff = staff;
        this.outbox = outbox;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public RolesView list() {
        List<Permission> catalogue = permissions.findAllByOrderBySortOrderAsc();
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : staff.countByRole()) counts.put((Long) row[0], (Long) row[1]);
        return new RolesView(
                catalogue.stream().map(p -> new PermissionView(p.getCode(), p.getLabel())).toList(),
                roles.findAllWithPermissions().stream().map(r -> view(r, catalogue, counts.getOrDefault(r.getId(), 0L))).toList());
    }

    /** {@code id} is the role code, or "new". */
    @Transactional
    public RoleView save(String id, RoleSaveRequest r) {
        List<Permission> catalogue = permissions.findAllByOrderBySortOrderAsc();
        boolean create = "new".equals(id);
        Role role;
        if (create) {
            if (r.label() == null || r.label().isBlank()) throw ApiException.validation("label", "Give the role a name.");
            role = new Role(uniqueCode(r.label()), r.label().trim());
        } else {
            role = roles.findByCode(id).orElseThrow(() -> ApiException.notFound("role", id));
            if (role.isLocked()) throw new ApiException(ErrorCode.FORBIDDEN, "LOCKED", "The Owner role always has full access.");
        }
        if (r.label() != null && !r.label().isBlank()) {
            String label = r.label().trim();
            roles.findByLabel(label).filter(other -> !other.getId().equals(role.getId())).ifPresent(other -> {
                throw ApiException.conflict("NAME_TAKEN", "“" + label + "” already exists.");
            });
            role.setLabel(label);
        }
        List<String> wanted = r.permissions();
        // "Add role" copies another role's permissions when copyFrom is set (it wins over the empty list the form sends)
        if (create && r.copyFrom() != null && !r.copyFrom().isBlank()) {
            Role source = roles.findByCode(r.copyFrom()).orElseThrow(() -> ApiException.validation("copyFrom", "That role doesn't exist"));
            wanted = source.permissionCodes(catalogue);
        }
        if (wanted != null) role.setPermissions(resolve(wanted, catalogue));
        Role saved = roles.save(role);

        outbox.publish("role", saved.getId(), EventTypes.ROLE_UPDATED, new RoleUpdatedEvent(saved.getId(), saved.getCode(), false, Instant.now()));
        audit.record(create ? "role.create" : "role.update", "role", saved.getCode(),
                (create ? "Created role " : "Updated role ") + saved.getLabel(),
                Map.of("permissions", String.join(", ", saved.permissionCodes(catalogue))));
        return view(saved, catalogue, create ? 0 : staff.countByRoleId(saved.getId()));
    }

    @Transactional
    public void delete(String id) {
        Role role = roles.findByCode(id).orElseThrow(() -> ApiException.notFound("role", id));
        if (role.isLocked()) throw new ApiException(ErrorCode.FORBIDDEN, "LOCKED", "The Owner role always has full access.");
        long inUse = staff.countByRoleId(role.getId());
        if (inUse > 0) {
            throw ApiException.conflict("IN_USE", inUse + " staff member(s) still have this role. Change their role first.");
        }
        roles.delete(role);
        outbox.publish("role", role.getId(), EventTypes.ROLE_UPDATED, new RoleUpdatedEvent(role.getId(), role.getCode(), true, Instant.now()));
        audit.record("role.delete", "role", role.getCode(), "Deleted role " + role.getLabel(), Map.of());
    }

    /** The role's permissions from the catalogue; codes that are not role permissions (e.g. "*") are ignored. */
    static Set<Permission> resolve(List<String> codes, List<Permission> catalogue) {
        Map<String, Permission> byCode = catalogue.stream().collect(Collectors.toMap(p -> p.getCode().toLowerCase(), Function.identity()));
        Set<Permission> out = new LinkedHashSet<>();
        for (String c : codes) {
            Permission p = c == null ? null : byCode.get(c.trim().toLowerCase());
            if (p != null) out.add(p);
        }
        return out;
    }

    /** "Driver dispatcher" → "driver-dispatcher" (suffixed -2, -3… when taken). */
    String uniqueCode(String label) {
        String base = slug(label);
        String code = base;
        for (int i = 2; roles.existsByCode(code); i++) code = base + "-" + i;
        return code;
    }

    static String slug(String label) {
        String s = Normalizer.normalize(label, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase()
                .replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        if (s.isEmpty()) s = "role";
        return s.length() > 40 ? s.substring(0, 40) : s;
    }

    private static RoleView view(Role r, List<Permission> catalogue, long staffCount) {
        return new RoleView(r.getCode(), r.getLabel(), r.permissionCodes(catalogue), r.isLocked(), staffCount);
    }
}
