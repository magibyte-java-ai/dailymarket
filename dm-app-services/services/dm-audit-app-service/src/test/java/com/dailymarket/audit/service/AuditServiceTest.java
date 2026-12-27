package com.dailymarket.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.audit.dto.AuditFilter;
import com.dailymarket.audit.repository.AuditEventRepository;
import com.dailymarket.audit.repository.AuditEventWriter;
import com.dailymarket.audit.repository.AuditEventWriter.NewAuditEvent;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.AdminActionEvent;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AuditServiceTest {

    AuditEventRepository repository = mock(AuditEventRepository.class);
    AuditEventWriter writer = mock(AuditEventWriter.class);
    AuditService service = new AuditService(repository, writer);

    @Test
    void storesStaffActionWithServiceNameFromApplicationName() {
        when(writer.insert(any())).thenReturn(true);
        var e = new AdminActionEvent("dm-catalog-app-service", "product.update", "product", "wild-grouper", 1L, "Aina Rahman",
                "Changed price of Wild Grouper", Map.of("price", "39.00"), "10.0.0.1", "trace-1", Instant.parse("2026-11-23T02:00:00Z"));
        UUID id = UUID.randomUUID();

        assertThat(service.record(id, "dm.catalog.admin.action.v1", e)).isTrue();

        ArgumentCaptor<NewAuditEvent> row = ArgumentCaptor.forClass(NewAuditEvent.class);
        verify(writer).insert(row.capture());
        assertThat(row.getValue().serviceName()).isEqualTo("catalog");
        assertThat(row.getValue().actorType()).isEqualTo("staff");
        assertThat(row.getValue().staffMemberId()).isEqualTo(1L);
        assertThat(row.getValue().action()).isEqualTo("Changed price of Wild Grouper");
        assertThat(row.getValue().detail()).isEqualTo("39.00");
        assertThat(row.getValue().afterState()).containsEntry("price", "39.00").containsEntry(AuditService.ACTION_CODE_KEY, "product.update");
        assertThat(row.getValue().eventId()).isEqualTo(id);
        assertThat(row.getValue().createdAt().toInstant()).isEqualTo(Instant.parse("2026-11-23T02:00:00Z"));
    }

    @Test
    void actionWithoutActorIsSystemAndMissingEntityIdIsDash() {
        when(writer.insert(any())).thenReturn(true);
        var e = new AdminActionEvent("unknown", "settings.sync", "settings", null, null, "guest",
                "Nightly sync", null, null, null, null);
        service.record(UUID.randomUUID(), "dm.delivery.admin.action.v1", e);

        ArgumentCaptor<NewAuditEvent> row = ArgumentCaptor.forClass(NewAuditEvent.class);
        verify(writer).insert(row.capture());
        assertThat(row.getValue().serviceName()).isEqualTo("delivery");
        assertThat(row.getValue().actorType()).isEqualTo("system");
        assertThat(row.getValue().staffName()).isNull();
        assertThat(row.getValue().entityId()).isEqualTo("-");
    }

    @Test
    void newAndOlderServiceNamesAreBothUnderstood() {
        assertThat(AuditService.serviceName("dm-order-app-service", null)).isEqualTo("order");
        assertThat(AuditService.serviceName("order-" + "service", null)).isEqualTo("order");
    }

    @Test
    void unknownServiceIsRejected() {
        assertThatThrownBy(() -> AuditService.serviceName("dm-cart-app-service", "dm.cart.admin.action.v1"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void dateFiltersAreValidated() {
        assertThatThrownBy(() -> AuditService.spec(new AuditFilter(null, null, null, null, null, null, "yesterday", null, null)))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> AuditService.spec(new AuditFilter(null, null, null, null, null, null, "2026-11-30", "2026-11-01", null)))
                .isInstanceOf(ApiException.class);
        assertThat(AuditService.parseTo("2026-11-30")).isEqualTo(AuditService.parseFrom("2026-12-01"));
    }
}
