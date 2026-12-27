package com.dailymarket.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.identity.domain.Role;
import com.dailymarket.identity.repository.PermissionRepository;
import com.dailymarket.identity.repository.RoleRepository;
import com.dailymarket.identity.repository.StaffRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class RoleServiceTest {

    RoleRepository roles = mock(RoleRepository.class);
    PermissionRepository permissions = mock(PermissionRepository.class);
    StaffRepository staff = mock(StaffRepository.class);
    OutboxPublisher outbox = mock(OutboxPublisher.class);
    AdminAudit audit = mock(AdminAudit.class);
    RoleService service = new RoleService(roles, permissions, staff, outbox, audit);

    private Role role(String code, boolean locked) {
        Role r = new Role(code, code);
        r.setLocked(locked);
        ReflectionTestUtils.setField(r, "id", 5L);
        return r;
    }

    @Test
    void ownerRoleIsLocked() {
        when(roles.findByCode("owner")).thenReturn(Optional.of(role("owner", true)));
        assertThatThrownBy(() -> service.delete("owner")).extracting(e -> ((ApiException) e).reason()).isEqualTo("LOCKED");
    }

    @Test
    void roleInUseCannotBeDeleted() {
        when(roles.findByCode("packer")).thenReturn(Optional.of(role("packer", false)));
        when(staff.countByRoleId(5L)).thenReturn(2L);
        assertThatThrownBy(() -> service.delete("packer"))
                .hasMessageContaining("2 staff member(s)")
                .extracting(e -> ((ApiException) e).reason()).isEqualTo("IN_USE");
        verify(roles, never()).delete(any());
    }

    @Test
    void unusedRoleIsDeletedWithEventAndAudit() {
        when(roles.findByCode("temp")).thenReturn(Optional.of(role("temp", false)));
        service.delete("temp");
        verify(roles).delete(any());
        verify(outbox).publish(any(), any(), any(), any());
        verify(audit).record(any(), any(), any(), any(), any());
    }

    @Test
    void codesAreSlugs() {
        assertThat(RoleService.slug("Driver dispatcher!")).isEqualTo("driver-dispatcher");
        assertThat(RoleService.slug("Café lead")).isEqualTo("cafe-lead");
    }
}
