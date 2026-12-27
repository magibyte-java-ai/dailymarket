package com.dailymarket.loyalty.mapper;

import com.dailymarket.loyalty.domain.PointsTransaction;
import com.dailymarket.loyalty.domain.PointsTxnType;
import com.dailymarket.loyalty.domain.WalletTransaction;
import com.dailymarket.loyalty.domain.WalletTxnType;
import com.dailymarket.loyalty.dto.LoyaltyDtos.MyWalletTxn;
import com.dailymarket.loyalty.dto.LoyaltyDtos.PointsTxn;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletTxn;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.mapstruct.Mapper;

/**
 * Ledger rows → the API's txn shapes. The API knows fewer types than the ledger:
 * <ul>
 *   <li>wallet: refund | referral | credit | debit | spend ('restore', money given back when an order is canceled,
 *       shows as a credit);</li>
 *   <li>points: earn | redeem | restore | pending. Points earned on an order sit in the pending bucket until delivery,
 *       when a release moves them (−pending, +available). The customer sees one line per order: "pending" while it
 *       waits, then the "earn" line of the release; the bookkeeping rows (−pending, and +pending rows already
 *       released or canceled) are hidden.</li>
 * </ul>
 */
@Mapper
public interface LedgerMapper {

    default String walletType(WalletTxnType t) {
        return switch (t) {
            case REFUND -> "refund";
            case REFERRAL -> "referral";
            case DEBIT -> "debit";
            case SPEND -> "spend";
            default -> "credit";
        };
    }

    /** ref: order number, refund id, claim number or referral id; null for staff adjustments (internal keys). */
    default MyWalletTxn toView(WalletTransaction t) {
        String ref = "staff".equals(t.getReferenceType()) ? null : t.getReferenceId();
        return new MyWalletTxn(t.getPublicId().toString(), walletType(t.getTransactionType()), t.getAmount(), t.getNote(), ref,
                t.getCreatedAt());
    }

    default WalletTxn toAdminView(WalletTransaction t) {
        return new WalletTxn(t.getPublicId().toString(), walletType(t.getTransactionType()), t.getAmount(), t.getNote(), t.getCreatedAt());
    }

    /** History newest first (as given), with the pending-bucket bookkeeping folded as described above. */
    default List<PointsTxn> toPointsView(List<PointsTransaction> history) {
        Set<String> settled = new HashSet<>();
        for (PointsTransaction t : history) {
            if (PointsTransaction.PENDING.equals(t.getBalanceBucket()) && t.getPoints() < 0) settled.add(key(t));
        }
        List<PointsTxn> out = new ArrayList<>();
        for (PointsTransaction t : history) {
            boolean pending = PointsTransaction.PENDING.equals(t.getBalanceBucket());
            if (pending && (t.getPoints() < 0 || settled.contains(key(t)))) continue;
            String type;
            if (pending) type = "pending";
            else if (t.getPoints() < 0) type = "redeem";
            else if (t.getTransactionType() == PointsTxnType.RESTORE || t.getTransactionType() == PointsTxnType.CANCEL) type = "restore";
            else type = "earn";
            String ref = "staff".equals(t.getReferenceType()) ? null : t.getReferenceId();
            out.add(new PointsTxn(t.getPublicId().toString(), type, t.getPoints(), t.getNote(), ref,
                    pending ? "pending" : "available", t.getExpiresOn(), t.getCreatedAt()));
        }
        return out;
    }

    private static String key(PointsTransaction t) {
        return t.getReferenceType() + ":" + t.getReferenceId();
    }
}
