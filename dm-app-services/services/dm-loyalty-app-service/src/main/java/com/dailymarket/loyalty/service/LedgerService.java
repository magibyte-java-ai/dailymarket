package com.dailymarket.loyalty.service;

import com.dailymarket.loyalty.domain.PointsTransaction;
import com.dailymarket.loyalty.domain.PointsTxnType;
import com.dailymarket.loyalty.domain.WalletTxnType;
import com.dailymarket.loyalty.repository.LedgerRepository;
import com.dailymarket.loyalty.repository.LedgerRepository.Entry;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.LoyaltyEvents.PointsChangedEvent;
import com.dailymarket.platform.events.LoyaltyEvents.WalletChangedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every ledger change goes through here: one row (idempotent on its reference) plus WalletChangedEvent /
 * PointsChangedEvent in the same transaction. Nothing is published when the entry already existed.
 */
@Service
public class LedgerService {

    public static final String REF_ORDER = "order";
    public static final String REF_CLAIM = "claim";
    public static final String REF_REFUND = "refund";
    public static final String REF_REFERRAL = "referral";
    public static final String REF_STAFF = "staff";

    private final LedgerRepository ledger;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public LedgerService(LedgerRepository ledger, OutboxPublisher outbox, Clock clock) {
        this.ledger = ledger;
        this.outbox = outbox;
        this.clock = clock;
    }

    public record WalletChange(Entry entry, BigDecimal amount, BigDecimal balance) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<WalletChange> wallet(Long customerId, WalletTxnType type, BigDecimal amount, String note,
                                         String referenceType, String referenceId, Long staffMemberId) {
        Optional<Entry> entry = ledger.insertWallet(customerId, type.dbValue(), amount, note, referenceType, referenceId, staffMemberId);
        if (entry.isEmpty()) return Optional.empty();
        BigDecimal balance = ledger.walletBalance(customerId);
        outbox.publish("wallet", customerId, EventTypes.WALLET_CHANGED,
                new WalletChangedEvent(customerId, amount, balance, type.dbValue(), clock.instant()));
        return Optional.of(new WalletChange(entry.get(), amount, balance));
    }

    /** One points row; publishes PointsChangedEvent (reason = type, suffixed "_pending" for the pending bucket). */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean points(Long customerId, PointsTxnType type, String bucket, int points, String note,
                          String referenceType, String referenceId, LocalDate expiresOn) {
        if (!ledger.insertPoints(customerId, type.dbValue(), bucket, points, note, referenceType, referenceId, expiresOn).isPresent()) {
            return false;
        }
        publishPoints(customerId, points, PointsTransaction.PENDING.equals(bucket) ? type.dbValue() + "_pending" : type.dbValue());
        return true;
    }

    /** pending → available (two rows: −pending, +available), published once as +points available. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean release(Long customerId, int points, String note, String referenceId, LocalDate expiresOn) {
        boolean out = ledger.insertPoints(customerId, PointsTxnType.RELEASE.dbValue(), PointsTransaction.PENDING, -points, note,
                REF_ORDER, referenceId, null).isPresent();
        boolean in = ledger.insertPoints(customerId, PointsTxnType.RELEASE.dbValue(), PointsTransaction.AVAILABLE, points, note,
                REF_ORDER, referenceId, expiresOn).isPresent();
        if (in) publishPoints(customerId, points, PointsTxnType.RELEASE.dbValue());
        return out || in;
    }

    private void publishPoints(Long customerId, int points, String reason) {
        outbox.publish("points", customerId, EventTypes.POINTS_CHANGED,
                new PointsChangedEvent(customerId, points, ledger.availablePoints(customerId), reason, clock.instant()));
    }
}
