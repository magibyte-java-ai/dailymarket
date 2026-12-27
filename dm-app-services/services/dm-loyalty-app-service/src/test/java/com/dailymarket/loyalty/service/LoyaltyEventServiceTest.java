package com.dailymarket.loyalty.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.loyalty.domain.PointsTxnType;
import com.dailymarket.loyalty.domain.Referral;
import com.dailymarket.loyalty.domain.ReferralCode;
import com.dailymarket.loyalty.domain.ReferralStatus;
import com.dailymarket.loyalty.domain.WalletTxnType;
import com.dailymarket.loyalty.repository.LedgerRepository;
import com.dailymarket.loyalty.repository.LedgerRepository.Entry;
import com.dailymarket.loyalty.repository.ReferralCodeRepository;
import com.dailymarket.loyalty.repository.ReferralInviteRepository;
import com.dailymarket.loyalty.repository.ReferralRepository;
import com.dailymarket.platform.events.CareEvents.ClaimResolvedEvent;
import com.dailymarket.platform.events.CustomerEvents.CustomerDeletedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.IdentityEvents.UserRegisteredEvent;
import com.dailymarket.platform.events.LoyaltyEvents.ReferralRewardedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCanceledEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderDeliveredEvent;
import com.dailymarket.platform.events.OrderEvents.OrderTotals;
import com.dailymarket.platform.events.PaymentEvents.RefundCompletedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class LoyaltyEventServiceTest {

    final Clock clock = Clock.fixed(Instant.parse("2026-11-28T02:00:00Z"), ZoneOffset.UTC);
    LedgerRepository repo = mock(LedgerRepository.class);
    LedgerService ledger = mock(LedgerService.class);
    ReferralService referralService = mock(ReferralService.class);
    ReferralCodeRepository codes = mock(ReferralCodeRepository.class);
    ReferralRepository referrals = mock(ReferralRepository.class);
    ReferralInviteRepository invites = mock(ReferralInviteRepository.class);
    SettingsService settings = mock(SettingsService.class);
    OutboxPublisher outbox = mock(OutboxPublisher.class);
    LoyaltyEventService service;

    @BeforeEach
    void setUp() {
        when(settings.current()).thenReturn(SettingsService.DEFAULTS);
        service = new LoyaltyEventService(repo, ledger, referralService, codes, referrals, invites, settings, outbox, clock);
    }

    static OrderTotals totals(int pointsUsed, String wallet, int toEarn) {
        return new OrderTotals(new BigDecimal("100"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                pointsUsed, BigDecimal.ZERO, new BigDecimal(wallet), new BigDecimal("80"), BigDecimal.ZERO, toEarn);
    }

    @Test
    void orderPlacedDebitsPointsAndWalletAndEarnsPending() {
        service.onOrderPlaced(new OrderCreatedEvent(5L, UUID.randomUUID(), "DM-900001", 1L, "c-1", "fpx", null,
                totals(500, "10.00", 67), null, List.of(), Instant.now()));
        verify(repo).ensureAccounts(1L);
        verify(ledger).points(1L, PointsTxnType.REDEEM, "available", -500, "Used on DM-900001", "order", "DM-900001", null);
        verify(ledger).wallet(1L, WalletTxnType.SPEND, new BigDecimal("-10.00"), "Paid towards DM-900001", "order", "DM-900001", null);
        verify(ledger).points(1L, PointsTxnType.EARN, "pending", 67, "Order DM-900001 placed", "order", "DM-900001", null);
    }

    @Test
    void orderWithoutRewardsTouchesNoLedger() {
        service.onOrderPlaced(new OrderCreatedEvent(5L, UUID.randomUUID(), "DM-900002", 1L, "c-1", "cod", null,
                totals(0, "0", 0), null, List.of(), Instant.now()));
        verify(ledger, never()).points(any(), any(), any(), anyInt(), any(), any(), any(), any());
        verify(ledger, never()).wallet(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void cancelRestoresWhatTheLedgerShowsAndDropsPendingPoints() {
        when(repo.pointsOf("order", "DM-900001", "redeem", "available")).thenReturn(Optional.of(-500));
        when(repo.walletAmount("order", "DM-900001", "spend")).thenReturn(Optional.of(new BigDecimal("-10.00")));
        when(repo.pointsFor(1L, "order", "DM-900001", "pending")).thenReturn(67);
        service.onOrderCanceled(new OrderCanceledEvent(5L, "DM-900001", 1L, "customer", "fpx", 500, new BigDecimal("10.00"), null, Instant.now()));
        verify(ledger).points(1L, PointsTxnType.RESTORE, "available", 500, "Returned: DM-900001 was canceled", "order", "DM-900001", null);
        verify(ledger).wallet(1L, WalletTxnType.RESTORE, new BigDecimal("10.00"), "Returned: DM-900001 was canceled", "order", "DM-900001", null);
        verify(ledger).points(1L, PointsTxnType.CANCEL, "pending", -67, "Order DM-900001 canceled", "order", "DM-900001", null);
    }

    @Test
    void cancelOfAnOrderThatTookNothingDoesNothing() {
        when(repo.pointsOf(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(repo.walletAmount(any(), any(), any())).thenReturn(Optional.empty());
        service.onOrderCanceled(new OrderCanceledEvent(5L, "DM-900003", 1L, "x", "fpx", 0, BigDecimal.ZERO, null, Instant.now()));
        verify(ledger, never()).wallet(any(), any(), any(), any(), any(), any(), any());
        verify(ledger, never()).points(any(), any(), any(), anyInt(), any(), any(), any(), any());
    }

    @Test
    void deliveryReleasesPendingPointsForAYear() {
        when(repo.pointsFor(1L, "order", "DM-900001", "pending")).thenReturn(67);
        when(referrals.findByRefereeCustomerId(1L)).thenReturn(Optional.empty());
        service.onOrderDelivered(new OrderDeliveredEvent(5L, "DM-900001", 1L, new BigDecimal("80"), 67, List.of(), Instant.parse("2026-11-28T02:00:00Z")));
        verify(ledger).release(1L, 67, "Order DM-900001 delivered", "DM-900001", LocalDate.of(2027, 11, 28));
    }

    @Test
    void firstDeliveredOrderAboveMinimumRewardsTheReferrer() {
        Referral r = new Referral(30L, 2L, new BigDecimal("10.00"));
        ReflectionTestUtils.setField(r, "id", 8L);
        ReferralCode code = new ReferralCode();
        ReflectionTestUtils.setField(code, "customerId", 1L);
        when(referrals.findByRefereeCustomerId(2L)).thenReturn(Optional.of(r));
        when(codes.findById(30L)).thenReturn(Optional.of(code));
        when(ledger.wallet(eq(1L), eq(WalletTxnType.REFERRAL), any(), anyString(), eq("referral"), eq("8"), isNull()))
                .thenReturn(Optional.of(new LedgerService.WalletChange(new Entry(1L, UUID.randomUUID(), OffsetDateTime.now()), BigDecimal.TEN, BigDecimal.TEN)));

        service.onOrderDelivered(new OrderDeliveredEvent(77L, "DM-900010", 2L, new BigDecimal("72.50"), 0, List.of(), Instant.now()));

        assertThat(r.getStatus()).isEqualTo(ReferralStatus.COMPLETED);
        assertThat(r.getQualifyingOrderId()).isEqualTo(77L);
        verify(invites).markCompleted(8L);
        verify(outbox).publish(eq("referral"), eq(1L), eq(EventTypes.REFERRAL_REWARDED), any(ReferralRewardedEvent.class));
    }

    @Test
    void firstDeliveredOrderBelowMinimumRejectsTheReferral() {
        Referral r = new Referral(30L, 2L, new BigDecimal("10.00"));
        when(referrals.findByRefereeCustomerId(2L)).thenReturn(Optional.of(r));
        service.onOrderDelivered(new OrderDeliveredEvent(77L, "DM-900011", 2L, new BigDecimal("40.00"), 0, List.of(), Instant.now()));
        assertThat(r.getStatus()).isEqualTo(ReferralStatus.REJECTED);
        verify(ledger, never()).wallet(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void walletRefundsAndClaimsAreCreditedOnlyForWalletSettlement() {
        service.onRefundCompleted(new RefundCompletedEvent(5L, "DM-1", 44L, 1L, new BigDecimal("3.60"), "original", "x", Instant.now()));
        verify(ledger, never()).wallet(any(), any(), any(), any(), any(), any(), any());
        service.onRefundCompleted(new RefundCompletedEvent(5L, "DM-1", 44L, 1L, new BigDecimal("3.60"), "wallet", "x", Instant.now()));
        verify(ledger).wallet(1L, WalletTxnType.REFUND, new BigDecimal("3.60"), "Refund for DM-1", "refund", "44", null);
        service.onClaimResolved(new ClaimResolvedEvent(9L, "CLM-1", 5L, 1L, "approve", new BigDecimal("5.00"), "wallet", "", Instant.now()));
        verify(ledger).wallet(1L, WalletTxnType.REFUND, new BigDecimal("5.00"), "Refund for problem report CLM-1", "claim", "CLM-1", null);
        service.onClaimResolved(new ClaimResolvedEvent(9L, "CLM-2", 5L, 1L, "reject", new BigDecimal("5.00"), "wallet", "", Instant.now()));
        verify(ledger, never()).wallet(any(), any(), any(), any(), eq("claim"), eq("CLM-2"), any());
    }

    @Test
    void registrationCreatesAccountsCodeAndReferral() {
        ReferralCode code = new ReferralCode();
        ReflectionTestUtils.setField(code, "id", 30L);
        ReflectionTestUtils.setField(code, "customerId", 1L);
        when(codes.findByCode("johndaily10")).thenReturn(Optional.of(code));
        when(repo.insertReferral(30L, 7L, new BigDecimal("10.00"))).thenReturn(Optional.of(12L));
        service.onUserRegistered(new UserRegisteredEvent(7L, UUID.randomUUID(), "a@b.com", "0123456789", "Priya", "en", "password", "johndaily10", Instant.now()));
        verify(repo).ensureAccounts(7L);
        verify(referralService).ensureCode(7L, "Priya");
        verify(invites).linkJoined(30L, 12L, "a@b.com", "0123456789");
    }

    @Test
    void deletionFreezesTheWallet() {
        service.onCustomerDeleted(new CustomerDeletedEvent(3L, Instant.now()));
        verify(repo).freezeWallet(3L);
    }
}
