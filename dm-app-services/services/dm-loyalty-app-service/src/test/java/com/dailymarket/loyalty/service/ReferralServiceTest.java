package com.dailymarket.loyalty.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.loyalty.config.LoyaltyProperties;
import com.dailymarket.loyalty.domain.LoyaltySettings;
import com.dailymarket.loyalty.domain.Referral;
import com.dailymarket.loyalty.domain.ReferralCode;
import com.dailymarket.loyalty.domain.WalletTxnType;
import com.dailymarket.loyalty.dto.LoyaltyDtos.InviteRequest;
import com.dailymarket.loyalty.dto.LoyaltyDtos.RedeemRequest;
import com.dailymarket.loyalty.repository.LedgerRepository;
import com.dailymarket.loyalty.repository.LedgerRepository.Entry;
import com.dailymarket.loyalty.repository.ReferralCodeRepository;
import com.dailymarket.loyalty.repository.ReferralInviteRepository;
import com.dailymarket.loyalty.repository.ReferralRepository;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ReferralServiceTest {

    ReferralCodeRepository codes = mock(ReferralCodeRepository.class);
    ReferralRepository referrals = mock(ReferralRepository.class);
    ReferralInviteRepository invites = mock(ReferralInviteRepository.class);
    LedgerRepository ledger = mock(LedgerRepository.class);
    LedgerService ledgerService = mock(LedgerService.class);
    SettingsService settings = mock(SettingsService.class);
    ReferralService service = new ReferralService(codes, referrals, invites, ledger, ledgerService, settings,
            new LoyaltyProperties("https://shop.example/"), Clock.systemUTC());

    {
        when(settings.current()).thenReturn(new LoyaltySettings(1, 100, 500, new BigDecimal("50.00"), new BigDecimal("10.00"), new BigDecimal("60.00")));
    }

    static ReferralCode code(long id, long customerId, String code) {
        ReferralCode c = new ReferralCode();
        ReflectionTestUtils.setField(c, "id", id);
        ReflectionTestUtils.setField(c, "customerId", customerId);
        ReflectionTestUtils.setField(c, "code", code);
        return c;
    }

    static String reason(Throwable t) {
        return ((ApiException) t).reason();
    }

    @Test
    void alreadyRedeemedWinsOverEverythingElse() {
        when(referrals.findByRefereeCustomerId(2L)).thenReturn(Optional.of(mock(Referral.class)));
        assertThatThrownBy(() -> service.redeem(2L, "Aina", new RedeemRequest("AINA10")))
                .satisfies(t -> assertThat(reason(t)).isEqualTo("ALREADY_REDEEMED"))
                .satisfies(t -> assertThat(((ApiException) t).fields()).containsKey("code"));
    }

    @Test
    void ownCodeIsA400AndUnknownCodeA404() {
        when(referrals.findByRefereeCustomerId(2L)).thenReturn(Optional.empty());
        when(codes.findByCustomerId(2L)).thenReturn(Optional.of(code(5, 2, "AINA10")));
        assertThatThrownBy(() -> service.redeem(2L, "Aina", new RedeemRequest("aina10")))
                .satisfies(t -> assertThat(reason(t)).isEqualTo("OWN_CODE"))
                .satisfies(t -> assertThat(((ApiException) t).code().status().value()).isEqualTo(400));
        when(codes.findByCode("NOPE99")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.redeem(2L, "Aina", new RedeemRequest("nope99")))
                .satisfies(t -> assertThat(((ApiException) t).code().status().value()).isEqualTo(404));
        verify(referrals, never()).saveAndFlush(any());
    }

    @Test
    void redeemingCreditsTheWelcomeRewardRightAway() {
        when(referrals.findByRefereeCustomerId(2L)).thenReturn(Optional.empty());
        when(codes.findByCustomerId(2L)).thenReturn(Optional.empty());
        when(codes.findByCode("JOHNDAILY10")).thenReturn(Optional.of(code(1, 1, "JOHNDAILY10")));
        Referral saved = mock(Referral.class);
        when(saved.getId()).thenReturn(77L);
        when(saved.getStatus()).thenReturn(com.dailymarket.loyalty.domain.ReferralStatus.JOINED);
        when(referrals.saveAndFlush(any())).thenReturn(saved);
        when(ledgerService.wallet(eq(2L), eq(WalletTxnType.REFERRAL), any(), anyString(), eq("referral"), eq("77-welcome"), any()))
                .thenReturn(Optional.of(new LedgerService.WalletChange(new Entry(1L, UUID.randomUUID(), OffsetDateTime.now()),
                        new BigDecimal("10.00"), new BigDecimal("10.00"))));
        when(ledger.walletBalance(2L)).thenReturn(new BigDecimal("10.00"));
        var res = service.redeem(2L, "Aina", new RedeemRequest(" johndaily10 "));
        assertThat(res.message()).isEqualTo("RM10.00 added to your wallet.");
        assertThat(res.wallet().balance()).isEqualByComparingTo("10.00");
    }

    @Test
    void invitesNeedAnEmailOrMalaysianMobileAndAreNotRepeated() {
        assertThatThrownBy(() -> service.invite(1L, new InviteRequest("not a contact")))
                .satisfies(t -> assertThat(((ApiException) t).fields()).containsKey("to"));
        when(codes.findByCustomerId(1L)).thenReturn(Optional.of(code(1, 1, "JOHNDAILY10")));
        when(ledger.inviteExists(1L, "0123456789")).thenReturn(true);
        assertThatThrownBy(() -> service.invite(1L, new InviteRequest("+60 12-345 6789")))
                .satisfies(t -> assertThat(reason(t)).isEqualTo("ALREADY_INVITED"));
    }

    @Test
    void contactsNormaliseMalaysianMobiles() {
        assertThat(Contacts.normalizeMyPhone("012-345 6789")).isEqualTo("0123456789");
        assertThat(Contacts.normalizeMyPhone("60111234567")).isEqualTo("0111234567");
        assertThat(Contacts.normalizeMyPhone("0312345678")).isNull();
        assertThat(Contacts.normalize("Mei.Ling@Example.com")).isEqualTo("mei.ling@example.com");
    }

    @Test
    void shareUrlUsesTheStorefront() {
        assertThat(new LoyaltyProperties("https://shop.example/").shareUrl("JOHN10")).isEqualTo("https://shop.example/?ref=JOHN10");
    }
}
