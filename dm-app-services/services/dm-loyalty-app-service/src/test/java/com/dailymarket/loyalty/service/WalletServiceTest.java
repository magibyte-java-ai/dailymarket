package com.dailymarket.loyalty.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.loyalty.domain.WalletTxnType;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletAdjustRequest;
import com.dailymarket.loyalty.mapper.LedgerMapper;
import com.dailymarket.loyalty.repository.LedgerRepository;
import com.dailymarket.loyalty.repository.LedgerRepository.Entry;
import com.dailymarket.loyalty.repository.WalletAccountRepository;
import com.dailymarket.loyalty.repository.WalletBalanceRepository;
import com.dailymarket.loyalty.repository.WalletTransactionRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WalletServiceTest {

    LedgerRepository repo = mock(LedgerRepository.class);
    LedgerService ledger = mock(LedgerService.class);
    AdminAudit audit = mock(AdminAudit.class);
    WalletService service = new WalletService(mock(WalletAccountRepository.class), mock(WalletBalanceRepository.class),
            mock(WalletTransactionRepository.class), repo, ledger, mock(LedgerMapper.class), audit);
    CurrentUser staff = new CurrentUser(3L, null, "Siti", Set.of("ADMIN"), Set.of("*"));

    @Test
    void creditUsesTheIdempotencyKeyAsReferenceAndAudits() {
        when(repo.walletExists(1L)).thenReturn(true);
        when(ledger.wallet(eq(1L), eq(WalletTxnType.CREDIT), any(), anyString(), eq("staff"), eq("idem-k1"), eq(3L)))
                .thenReturn(Optional.of(new LedgerService.WalletChange(new Entry(9L, UUID.randomUUID(), OffsetDateTime.now()),
                        new BigDecimal("10.00"), new BigDecimal("40.00"))));
        var res = service.adjust("usr_1", new WalletAdjustRequest(new BigDecimal("10"), " Late delivery "), staff, "k1");
        assertThat(res.balance()).isEqualByComparingTo("40.00");
        assertThat(res.txn().type()).isEqualTo("credit");
        assertThat(res.txn().note()).isEqualTo("Late delivery");
        verify(audit).record(eq("wallet.credit"),eq("customer"), eq("usr_1"), anyString(), anyMap());
    }

    @Test
    void negativeAmountIsADebit() {
        when(repo.walletExists(1L)).thenReturn(true);
        when(ledger.wallet(eq(1L), eq(WalletTxnType.DEBIT), eq(new BigDecimal("-5.00")), anyString(), anyString(), anyString(), eq(3L)))
                .thenReturn(Optional.of(new LedgerService.WalletChange(new Entry(9L, UUID.randomUUID(), OffsetDateTime.now()),
                        new BigDecimal("-5.00"), new BigDecimal("25.00"))));
        assertThat(service.adjust("1", new WalletAdjustRequest(new BigDecimal("-5"), "Correction"), staff, null).txn().type()).isEqualTo("debit");
    }

    @Test
    void reasonIsRequired() {
        assertThatThrownBy(() -> service.adjust("usr_1", new WalletAdjustRequest(BigDecimal.TEN, " "), staff, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("REASON_REQUIRED"));
        verify(ledger, never()).wallet(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void unknownWalletIs404AndZeroIsRefused() {
        when(repo.walletExists(7L)).thenReturn(false);
        assertThatThrownBy(() -> service.adjust("usr_7", new WalletAdjustRequest(BigDecimal.TEN, "x"), staff, null))
                .isInstanceOf(ApiException.class).hasMessageContaining("not found");
        assertThatThrownBy(() -> service.adjust("usr_7", new WalletAdjustRequest(BigDecimal.ZERO, "x"), staff, null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void duplicateReferenceIsAConflict() {
        when(repo.walletExists(1L)).thenReturn(true);
        when(ledger.wallet(any(), any(), any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.adjust("usr_1", new WalletAdjustRequest(BigDecimal.TEN, "x"), staff, "k1"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("ALREADY_APPLIED"));
    }

    @Test
    void referralCodeBaseComesFromTheName() {
        assertThat(ReferralService.base("John Daily", 1L)).isEqualTo("JOHNDAILY");
        assertThat(ReferralService.base(null, 42L)).isEqualTo("DM42");
        assertThat(ReferralService.base("Nur Aina binti Ahmad Rahman", 2L)).hasSize(12);
    }
}
