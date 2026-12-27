package com.dailymarket.loyalty.service;

import static com.dailymarket.loyalty.domain.PointsTransaction.AVAILABLE;
import static com.dailymarket.loyalty.domain.PointsTransaction.PENDING;

import com.dailymarket.loyalty.domain.LoyaltySettings;
import com.dailymarket.loyalty.domain.PointsTxnType;
import com.dailymarket.loyalty.domain.Referral;
import com.dailymarket.loyalty.domain.ReferralCode;
import com.dailymarket.loyalty.domain.ReferralStatus;
import com.dailymarket.loyalty.domain.WalletTxnType;
import com.dailymarket.loyalty.repository.LedgerRepository;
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
import com.dailymarket.platform.events.PaymentEvents.RefundCompletedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What loyalty does on other services' events (CONVENTIONS §5). Runs inside the listener's transaction (after the
 * inbox check). Every ledger row carries the order number / claim number / refund id as its reference, and the
 * unique reference constraints make a second booking impossible even without the inbox.
 */
@Service
public class LoyaltyEventService {

    private static final Logger log = LoggerFactory.getLogger(LoyaltyEventService.class);
    private static final ZoneId MYT = ZoneId.of("Asia/Kuala_Lumpur");

    private final LedgerRepository ledgerRepo;
    private final LedgerService ledger;
    private final ReferralService referralService;
    private final ReferralCodeRepository codes;
    private final ReferralRepository referrals;
    private final ReferralInviteRepository invites;
    private final SettingsService settings;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public LoyaltyEventService(LedgerRepository ledgerRepo, LedgerService ledger, ReferralService referralService,
                               ReferralCodeRepository codes, ReferralRepository referrals, ReferralInviteRepository invites,
                               SettingsService settings, OutboxPublisher outbox, Clock clock) {
        this.ledgerRepo = ledgerRepo;
        this.ledger = ledger;
        this.referralService = referralService;
        this.codes = codes;
        this.referrals = referrals;
        this.invites = invites;
        this.settings = settings;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Accounts, own referral code, and a 'joined' referral when the sign-up used a friend's code. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void onUserRegistered(UserRegisteredEvent e) {
        ledgerRepo.ensureAccounts(e.userId());
        referralService.ensureCode(e.userId(), e.fullName());
        if (e.referralCode() == null || e.referralCode().isBlank()) return;
        ReferralCode code = codes.findByCode(e.referralCode().strip()).orElse(null);
        if (code == null || code.getCustomerId().equals(e.userId())) {
            log.info("Sign-up {} used unknown or own referral code {}: ignored", e.userId(), e.referralCode());
            return;
        }
        ledgerRepo.insertReferral(code.getId(), e.userId(), settings.current().getReferralRewardAmount())
                .ifPresent(referralId -> {
                    invites.linkJoined(code.getId(), referralId, e.email(), e.phone());
                    referralService.creditWelcome(e.userId(), referralId, code.getCode());
                });
    }

    /** Debit the points and wallet used; earn points as pending until delivery. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void onOrderPlaced(OrderCreatedEvent e) {
        if (e.customerId() == null || e.totals() == null) return;
        Long c = e.customerId();
        String ref = e.orderNumber();
        ledgerRepo.ensureAccounts(c);
        if (e.totals().pointsUsed() > 0) {
            ledger.points(c, PointsTxnType.REDEEM, AVAILABLE, -e.totals().pointsUsed(), "Used on " + ref, LedgerService.REF_ORDER, ref, null);
        }
        if (positive(e.totals().walletAmount())) {
            ledger.wallet(c, WalletTxnType.SPEND, e.totals().walletAmount().negate(), "Paid towards " + ref, LedgerService.REF_ORDER, ref, null);
        }
        if (e.totals().pointsToEarn() > 0) {
            ledger.points(c, PointsTxnType.EARN, PENDING, e.totals().pointsToEarn(), "Order " + ref + " placed", LedgerService.REF_ORDER, ref, null);
        }
    }

    /** Give back exactly what the order took (amounts read from the ledger), and drop its pending points. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void onOrderCanceled(OrderCanceledEvent e) {
        if (e.customerId() == null) return;
        Long c = e.customerId();
        String ref = e.orderNumber();
        String note = "Returned: " + ref + " was canceled";
        ledgerRepo.pointsOf(LedgerService.REF_ORDER, ref, PointsTxnType.REDEEM.dbValue(), AVAILABLE)
                .ifPresent(p -> ledger.points(c, PointsTxnType.RESTORE, AVAILABLE, -p, note, LedgerService.REF_ORDER, ref, null));
        ledgerRepo.walletAmount(LedgerService.REF_ORDER, ref, WalletTxnType.SPEND.dbValue())
                .ifPresent(a -> ledger.wallet(c, WalletTxnType.RESTORE, a.negate(), note, LedgerService.REF_ORDER, ref, null));
        int pending = ledgerRepo.pointsFor(c, LedgerService.REF_ORDER, ref, PENDING);
        if (pending > 0) {
            ledger.points(c, PointsTxnType.CANCEL, PENDING, -pending, "Order " + ref + " canceled", LedgerService.REF_ORDER, ref, null);
        }
    }

    /**
     * Release pending points (they expire a year later). Referral: on the referee's first delivered order the
     * referral completes (order total ≥ referral_min_order_amount: the referrer's wallet is credited and
     * ReferralRewardedEvent published) or is rejected (below the minimum).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void onOrderDelivered(OrderDeliveredEvent e) {
        if (e.customerId() == null) return;
        Long c = e.customerId();
        String ref = e.orderNumber();
        ledgerRepo.ensureAccounts(c);
        LocalDate deliveredOn = (e.occurredAt() == null ? clock.instant() : e.occurredAt()).atZone(MYT).toLocalDate();
        String note = "Order " + ref + " delivered";
        int pending = ledgerRepo.pointsFor(c, LedgerService.REF_ORDER, ref, PENDING);
        if (pending > 0) {
            ledger.release(c, pending, note, ref, deliveredOn.plusYears(1));
        } else if (e.pointsToEarn() > 0 && ledgerRepo.pointsOf(LedgerService.REF_ORDER, ref, PointsTxnType.EARN.dbValue(), PENDING).isEmpty()) {
            // order.placed never reached us: earn straight into available
            ledger.points(c, PointsTxnType.EARN, AVAILABLE, e.pointsToEarn(), note, LedgerService.REF_ORDER, ref, deliveredOn.plusYears(1));
        }
        rewardReferral(e);
    }

    private void rewardReferral(OrderDeliveredEvent e) {
        Referral r = referrals.findByRefereeCustomerId(e.customerId()).orElse(null);
        if (r == null || r.getStatus() != ReferralStatus.JOINED) return;
        LoyaltySettings s = settings.current();
        r.setQualifyingOrderId(e.orderId());
        if (e.total() == null || e.total().compareTo(s.getReferralMinOrderAmount()) < 0) {
            r.setStatus(ReferralStatus.REJECTED);
            log.info("Referral {}: first delivered order {} is below the minimum", r.getId(), e.orderNumber());
            return;
        }
        r.setStatus(ReferralStatus.COMPLETED);
        r.setCompletedAt(OffsetDateTime.now(clock));
        referrals.saveAndFlush(r);
        invites.markCompleted(r.getId());
        Long referrer = codes.findById(r.getReferralCodeId()).map(ReferralCode::getCustomerId).orElse(null);
        if (referrer == null || !positive(r.getRewardAmount())) return;
        ledgerRepo.ensureAccounts(referrer);
        ledger.wallet(referrer, WalletTxnType.REFERRAL, r.getRewardAmount(), "Your friend completed their first order",
                        LedgerService.REF_REFERRAL, String.valueOf(r.getId()), null)
                .ifPresent(ch -> outbox.publish("referral", referrer, EventTypes.REFERRAL_REWARDED,
                        new ReferralRewardedEvent(referrer, e.customerId(), r.getRewardAmount(), clock.instant())));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onRefundCompleted(RefundCompletedEvent e) {
        if (!"wallet".equalsIgnoreCase(e.destination()) || e.customerId() == null || !positive(e.amount())) return;
        ledgerRepo.ensureAccounts(e.customerId());
        ledger.wallet(e.customerId(), WalletTxnType.REFUND, e.amount(), "Refund for " + e.orderNumber(),
                LedgerService.REF_REFUND, String.valueOf(e.refundId() != null ? e.refundId() : e.orderNumber()), null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onClaimResolved(ClaimResolvedEvent e) {
        if (!"wallet".equalsIgnoreCase(e.settlement()) || "reject".equalsIgnoreCase(e.decision())
                || e.customerId() == null || !positive(e.amount())) return;
        ledgerRepo.ensureAccounts(e.customerId());
        String ref = e.claimNumber() != null ? e.claimNumber() : String.valueOf(e.claimId());
        ledger.wallet(e.customerId(), WalletTxnType.REFUND, e.amount(), "Refund for problem report " + ref, LedgerService.REF_CLAIM, ref, null);
    }

    /** PDPA erasure: the wallet is frozen (no more spending); the ledger stays for accounting. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void onCustomerDeleted(CustomerDeletedEvent e) {
        if (e.customerId() != null) ledgerRepo.freezeWallet(e.customerId());
    }

    private static boolean positive(BigDecimal v) {
        return v != null && v.signum() > 0;
    }
}
