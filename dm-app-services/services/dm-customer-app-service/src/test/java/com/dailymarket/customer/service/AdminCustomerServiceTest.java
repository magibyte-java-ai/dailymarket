package com.dailymarket.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.customer.client.IdentityClient;
import com.dailymarket.customer.client.LoyaltyClient;
import com.dailymarket.customer.client.OrderClient;
import com.dailymarket.customer.domain.CustomerNote;
import com.dailymarket.customer.domain.CustomerProfile;
import com.dailymarket.customer.dto.AdminCustomerDtos.UpdateRequest;
import com.dailymarket.customer.repository.ConsentStateRepository;
import com.dailymarket.customer.repository.CustomerAddressRepository;
import com.dailymarket.customer.repository.CustomerNoteRepository;
import com.dailymarket.customer.repository.CustomerProfileRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

class AdminCustomerServiceTest {

    CustomerProfileRepository profiles = mock(CustomerProfileRepository.class);
    CustomerNoteRepository notes = mock(CustomerNoteRepository.class);
    ConsentStateRepository consentStates = mock(ConsentStateRepository.class);
    AddressService addressService = mock(AddressService.class);
    AccountService accountService = mock(AccountService.class);
    LoyaltyClient loyalty = mock(LoyaltyClient.class);
    IdentityClient identity = mock(IdentityClient.class);
    OrderClient orders = mock(OrderClient.class);
    AdminAudit audit = mock(AdminAudit.class);
    AdminCustomerService service;
    CustomerProfile mei;

    @BeforeEach
    void setUp() {
        service = new AdminCustomerService(profiles, mock(CustomerAddressRepository.class), notes, consentStates,
                new ProfileLookup(profiles), addressService, accountService, loyalty, identity, orders, audit, 5000);
        mei = new CustomerProfile(4L);
        mei.setFullName("Mei Ling Tan");
        when(profiles.findById(4L)).thenReturn(Optional.of(mei));
        when(consentStates.findById(any())).thenReturn(Optional.empty());
    }

    @Test
    void blockingNeedsAReasonPushesStatusToIdentityAndAudits() {
        var res = service.update("usr_4", new UpdateRequest(true, null, null, null));
        assertThat(res.blocked()).isTrue();
        assertThat(res.status()).isEqualTo("blocked");
        assertThat(mei.getBlockedReason()).isEqualTo("Blocked by staff");
        verify(identity).updateStatus(4L, "blocked");
        verify(audit).record(eq("customer.block"), eq("customer"), eq("usr_4"), anyString(), anyMap());
    }

    @Test
    void unblockingClearsTheReason() {
        mei.setBlocked(true);
        mei.setBlockedReason("COD");
        service.update("4", new UpdateRequest(false, null, null, null));
        assertThat(mei.isBlocked()).isFalse();
        assertThat(mei.getBlockedReason()).isNull();
        verify(identity).updateStatus(4L, "active");
    }

    @Test
    void identityOutageFailsTheUpdate() {
        doThrow(new ResourceAccessException("down")).when(identity).updateStatus(any(), any());
        assertThatThrownBy(() -> service.update("usr_4", new UpdateRequest(true, "x", null, null)))
                .isInstanceOf(ResourceAccessException.class);
        verify(audit, never()).record(any(), any(), any(), any(), anyMap());
    }

    @Test
    void noStatusChangeDoesNotCallIdentity() {
        service.update("usr_4", new UpdateRequest(false, null, null, null));
        verify(identity, never()).updateStatus(any(), any());
    }

    @Test
    void unknownCustomerIs404() {
        when(profiles.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get("usr_99")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.get("abc")).isInstanceOf(ApiException.class);
    }

    @Test
    void detailDegradesWhenLoyaltyIsDown() {
        when(loyalty.activity(4L, 20)).thenReturn(Optional.empty());
        when(orders.ordersOf(4L, 50)).thenReturn(Optional.empty());
        when(orders.stats(any())).thenReturn(Optional.empty());
        when(addressService.listWithoutZones(4L)).thenReturn(List.of());
        when(notes.findByCustomerIdOrderByCreatedAtDescIdDesc(4L)).thenReturn(List.of());
        var d = service.get("usr_4");
        assertThat(d.balancesAvailable()).isFalse();
        assertThat(d.wallet()).isNull();
        assertThat(d.ordersAvailable()).isFalse();
        assertThat(d.orders()).isEmpty();

        var txn = new LoyaltyClient.WalletTxn("t1", "credit", new BigDecimal("5.00"), "Goodwill", null, java.time.OffsetDateTime.now());
        when(loyalty.activity(4L, 20)).thenReturn(Optional.of(new LoyaltyClient.Activity(
                new LoyaltyClient.Wallet(new BigDecimal("30.00"), "MYR", false, List.of(txn)),
                new LoyaltyClient.Points(1314, 0, new BigDecimal("13.14"), "member", List.of()), "MEI10")));
        when(orders.stats(any())).thenReturn(Optional.of(java.util.Map.of(4L, new OrderClient.OrderStats(4L, 2, new BigDecimal("88.50"), null))));
        when(orders.ordersOf(4L, 50)).thenReturn(Optional.of(List.of(java.util.Map.of("id", "DM-1"), java.util.Map.of("id", "DM-2"))));
        d = service.get("usr_4");
        assertThat(d.wallet()).isEqualByComparingTo("30.00");
        assertThat(d.points()).isEqualTo(1314);
        assertThat(d.walletTxns()).extracting(t -> t.note()).containsExactly("Goodwill");
        assertThat(d.orderCount()).isEqualTo(2);
        assertThat(d.spent()).isEqualByComparingTo("88.50");
    }

    @Test
    @SuppressWarnings("unchecked")
    void listSortsByOrderStatsInMemoryBiggestSpenderFirst() {
        CustomerProfile john = new CustomerProfile(1L);
        john.setFullName("John Daily");
        CustomerProfile ravi = new CustomerProfile(3L);
        ravi.setFullName("Ravi K");
        when(profiles.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(ravi, mei, john)));
        when(orders.stats(any())).thenReturn(Optional.of(java.util.Map.of(
                1L, new OrderClient.OrderStats(1L, 5, new BigDecimal("420.00"), java.time.OffsetDateTime.now()),
                4L, new OrderClient.OrderStats(4L, 1, new BigDecimal("35.00"), java.time.OffsetDateTime.now()))));
        var page = service.list(new AdminCustomerService.ListFilter(null, null, null, null),
                new com.dailymarket.platform.web.PageQuery(1, 2, null));
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).extracting(r -> r.id()).containsExactly("usr_1", "usr_4");
        var rows = service.list(new AdminCustomerService.ListFilter(null, null, null, null),
                new com.dailymarket.platform.web.PageQuery(2, 2, "spent,desc")).getContent();
        assertThat(rows).singleElement().satisfies(r -> {
            assertThat(r.id()).isEqualTo("usr_3");
            assertThat(r.orders()).isZero();
            assertThat(r.spent()).isEqualByComparingTo("0");
            assertThat(r.last()).isNull();
        });
    }

    @Test
    void notesAreRequiredAndCutTo500Characters() {
        assertThatThrownBy(() -> service.addNote("usr_4", new com.dailymarket.customer.dto.AdminCustomerDtos.NoteRequest("  "), null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fields()).containsEntry("text", "Write a note first."));
        when(notes.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        var staff = new com.dailymarket.platform.security.CurrentUser(9001L, null, "Aina Rahman", java.util.Set.of("ADMIN"), java.util.Set.of("*"));
        var n = service.addNote("usr_4", new com.dailymarket.customer.dto.AdminCustomerDtos.NoteRequest("x".repeat(600)), staff);
        assertThat(n.text()).hasSize(500);
        assertThat(n.by()).isEqualTo("Aina Rahman");
        assertThat(n.index()).isZero();
    }

    @Test
    void deleteNoteByIndexNewestFirst() {
        CustomerNote newest = new CustomerNote(4L, "new", 1L, "A");
        CustomerNote older = new CustomerNote(4L, "old", 1L, "B");
        when(notes.findByCustomerIdOrderByCreatedAtDescIdDesc(4L)).thenReturn(List.of(newest, older));
        service.deleteNote("usr_4", 1);
        verify(notes).delete(older);
        assertThatThrownBy(() -> service.deleteNote("usr_4", 2)).isInstanceOf(ApiException.class);
    }
}
