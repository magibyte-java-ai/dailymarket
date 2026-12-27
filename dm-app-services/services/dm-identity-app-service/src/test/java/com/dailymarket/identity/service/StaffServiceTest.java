package com.dailymarket.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.identity.config.IdentityProperties;
import com.dailymarket.identity.domain.Role;
import com.dailymarket.identity.domain.StaffMember;
import com.dailymarket.identity.domain.User;
import com.dailymarket.identity.dto.AdminDtos.StaffSaveRequest;
import com.dailymarket.identity.repository.RoleRepository;
import com.dailymarket.identity.repository.StaffRepository;
import com.dailymarket.identity.repository.UserRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** admin.staff.* rules from the web app (one Owner, no self-deactivation, no customer e-mails). */
class StaffServiceTest {

    StaffRepository staff = mock(StaffRepository.class);
    RoleRepository roles = mock(RoleRepository.class);
    UserRepository users = mock(UserRepository.class);
    TokenService tokens = mock(TokenService.class);
    AdminAudit audit = mock(AdminAudit.class);
    StaffService service;
    Role owner = role("owner", "Owner", true);
    Role packer = role("packer", "Packer", false);

    static Role role(String code, String label, boolean locked) {
        Role r = new Role(code, label);
        r.setLocked(locked);
        ReflectionTestUtils.setField(r, "id", (long) code.hashCode());
        return r;
    }

    @BeforeEach
    void setUp() {
        service = new StaffService(staff, roles, users, tokens, audit, new IdentityProperties());
        when(roles.findByCode("owner")).thenReturn(Optional.of(owner));
        when(roles.findByCode("packer")).thenReturn(Optional.of(packer));
        when(staff.findByEmail(any())).thenReturn(Optional.empty());
        when(users.findByEmail(any())).thenReturn(Optional.empty());
    }

    private StaffMember member(long id, Role role) {
        StaffMember s = new StaffMember("Kumar", "k@dailymarket.com.my", role);
        ReflectionTestUtils.setField(s, "id", id);
        when(staff.findByPublicId(s.getPublicId())).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    void inviteCreatesPendingStaff() {
        var saved = service.save("new", new StaffSaveRequest("Lee", "lee@dailymarket.com.my", "packer", null), 1L);
        assertThat(saved.created()).isTrue();
        assertThat(saved.staff().isInvitePending()).isTrue();
        verify(staff).save(any());
        verify(audit).record(eq("staff.invite"), eq("staff"), any(), any(), any());
    }

    @Test
    void nobodyElseCanBeOwner() {
        assertThatThrownBy(() -> service.save("new", new StaffSaveRequest("Lee", "lee@x.my", "owner", null), 1L))
                .satisfies(e -> assertThat(((ApiException) e).fields()).containsKey("role"));
        StaffMember s = member(5, packer);
        assertThatThrownBy(() -> service.save(s.getPublicId().toString(), new StaffSaveRequest("Kumar", s.getEmail(), "owner", true), 1L))
                .satisfies(e -> assertThat(((ApiException) e).fields()).containsKey("role"));
    }

    @Test
    void ownerRoleCantChange() {
        StaffMember s = member(1, owner);
        assertThatThrownBy(() -> service.save(s.getPublicId().toString(), new StaffSaveRequest("Aina", s.getEmail(), "packer", true), 9L))
                .extracting(e -> ((ApiException) e).reason()).isEqualTo("OWNER");
    }

    @Test
    void cantDeactivateOrRemoveYourself() {
        StaffMember s = member(5, packer);
        assertThatThrownBy(() -> service.save(s.getPublicId().toString(), new StaffSaveRequest("Kumar", s.getEmail(), "packer", false), 5L))
                .extracting(e -> ((ApiException) e).reason()).isEqualTo("SELF");
        assertThatThrownBy(() -> service.delete(s.getPublicId().toString(), 5L))
                .extracting(e -> ((ApiException) e).reason()).isEqualTo("SELF");
        verify(staff, never()).delete(any());
    }

    @Test
    void customerEmailIsTaken() {
        when(users.findByEmail("john@example.com")).thenReturn(Optional.of(User.withEmail("john@example.com")));
        assertThatThrownBy(() -> service.save("new", new StaffSaveRequest("John", "john@example.com", "packer", null), 1L))
                .extracting(e -> ((ApiException) e).reason()).isEqualTo("EMAIL_TAKEN");
    }

    @Test
    void removeIsAudited() {
        StaffMember s = member(5, packer);
        service.delete(s.getPublicId().toString(), 1L);
        verify(staff).delete(s);
        verify(audit).record(eq("staff.remove"), eq("staff"), any(), any(), any());
    }

    @Test
    void permissionsExpandWithAliases() {
        assertThat(StaffPermissions.expand(List.of("orders", "settings"), false)).containsExactly("orders", "settings", "content");
        assertThat(StaffPermissions.expand(List.of("orders"), true)).containsExactly("*", "orders");
    }
}
