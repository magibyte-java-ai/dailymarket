package com.dailymarket.identity.service;

import com.dailymarket.identity.config.IdentityProperties;
import com.dailymarket.identity.domain.Role;
import com.dailymarket.identity.domain.StaffMember;
import com.dailymarket.identity.dto.AdminDtos.StaffSaveRequest;
import com.dailymarket.identity.repository.RoleRepository;
import com.dailymarket.identity.repository.StaffRepository;
import com.dailymarket.identity.repository.UserRepository;
import com.dailymarket.identity.service.TokenService.Kind;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** admin.staff.*: invite, update and remove staff. The last active Owner can't be removed or demoted. */
@Service
public class StaffService {

    private static final Logger log = LoggerFactory.getLogger(StaffService.class);

    public record Saved(StaffMember staff, boolean created) {}

    static final String ONLY_ONE_OWNER = "There is only one owner. Pick another role.";

    private final StaffRepository staff;
    private final RoleRepository roles;
    private final UserRepository users;
    private final TokenService tokens;
    private final AdminAudit audit;
    private final IdentityProperties props;

    public StaffService(StaffRepository staff, RoleRepository roles, UserRepository users, TokenService tokens,
                        AdminAudit audit, IdentityProperties props) {
        this.staff = staff;
        this.roles = roles;
        this.users = users;
        this.tokens = tokens;
        this.audit = audit;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public List<StaffMember> list() {
        return staff.findAllWithRole();
    }

    @Transactional
    public Saved save(String id, StaffSaveRequest r) {
        return save(id, r, null);
    }

    /**
     * {@code id} is the staff public id, or "new" to invite. {@code actorId} (staff_members.id of the caller) can't
     * deactivate themselves. There is one Owner: nobody else can be given the locked role, and the Owner's role and
     * status can't be changed here.
     */
    @Transactional
    public Saved save(String id, StaffSaveRequest r, Long actorId) {
        Role role = roles.findByCode(r.role().trim()).orElseThrow(() -> ApiException.validation("role", "Pick a role"));
        boolean active = r.active() == null || r.active();
        String email = r.email().trim();
        staff.findByEmail(email).filter(other -> "new".equals(id) || !other.getPublicId().toString().equals(id)).ifPresent(other -> {
            throw ApiException.conflict("EMAIL_TAKEN", "That e-mail is already a staff member.");
        });
        if (users.findByEmail(email).isPresent()) {
            throw ApiException.conflict("EMAIL_TAKEN", "That e-mail belongs to a customer account.");
        }

        if ("new".equals(id)) {
            if (role.isLocked()) throw ApiException.validation("role", ONLY_ONE_OWNER);
            StaffMember s = new StaffMember(r.name().trim(), email, role);
            s.setActive(active);
            String invite = Secrets.newToken();
            s.setInviteTokenHash(Secrets.sha256(invite));
            s.setInvitedAt(OffsetDateTime.now(ZoneOffset.UTC));
            staff.save(s);
            if (props.isLogLinks()) {
                log.info("[dev] Staff invite link for {}: {}{}", s.getPublicId(), props.getPasswordReset().getInviteLinkBase(), invite);
            }
            // Staff are not customers, so the invite e-mail can't go through notification.requested (customerId);
            // the admin console shows the invite as pending until POST /auth/password accepts it.
            audit.record("staff.invite", "staff", s.getPublicId(), "Invited " + s.getFullName() + " as " + role.getLabel(),
                    Map.of("email", email, "role", role.getCode()));
            return new Saved(s, true);
        }

        StaffMember s = staff.findByPublicId(parse(id)).orElseThrow(() -> ApiException.notFound("staff member", id));
        if (s.getRole().isLocked() && (!role.isLocked() || !active)) {
            throw ApiException.conflict("OWNER", "The owner's role can't be changed.");
        }
        if (!s.getRole().isLocked() && role.isLocked()) throw ApiException.validation("role", ONLY_ONE_OWNER);
        if (actorId != null && actorId.equals(s.getId()) && !active) {
            throw ApiException.conflict("SELF", "You can't deactivate your own account.");
        }
        Map<String, Object> changes = new LinkedHashMap<>();
        if (!s.getFullName().equals(r.name().trim())) changes.put("name", r.name().trim());
        if (!s.getEmail().equalsIgnoreCase(email)) changes.put("email", email);
        if (!s.getRole().getId().equals(role.getId())) changes.put("role", role.getCode());
        if (s.isActive() != active) changes.put("active", active);
        s.setFullName(r.name().trim());
        s.setEmail(email);
        s.setRole(role);
        s.setActive(active);
        if (changes.containsKey("role") || !active) tokens.revokeAll(Kind.STAFF, s.getId());   // new permissions on next login
        if (!changes.isEmpty()) {
            audit.record("staff.update", "staff", s.getPublicId(), "Updated staff " + s.getFullName(), changes);
        }
        return new Saved(s, false);
    }

    @Transactional
    public void delete(String id) {
        delete(id, null);
    }

    @Transactional
    public void delete(String id, Long actorId) {
        StaffMember s = staff.findByPublicId(parse(id)).orElseThrow(() -> ApiException.notFound("staff member", id));
        if (s.getRole().isLocked()) throw ApiException.conflict("OWNER", "The owner can't be removed.");
        if (actorId != null && actorId.equals(s.getId())) throw ApiException.conflict("SELF", "You can't remove yourself.");
        staff.delete(s);   // refresh tokens cascade
        audit.record("staff.remove", "staff", s.getPublicId(), "Removed staff " + s.getFullName(), Map.of("role", s.getRole().getCode()));
    }

    private static UUID parse(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ApiException.notFound("staff", id);
        }
    }
}
