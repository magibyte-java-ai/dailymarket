package com.dailymarket.loyalty.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.loyalty.domain.PointsTransaction;
import com.dailymarket.loyalty.domain.PointsTxnType;
import com.dailymarket.loyalty.domain.WalletTransaction;
import com.dailymarket.loyalty.domain.WalletTxnType;
import com.dailymarket.loyalty.dto.LoyaltyDtos.PointsTxn;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class LedgerMapperTest {

    LedgerMapper mapper = new LedgerMapper() {};

    static PointsTransaction pts(PointsTxnType type, String bucket, int points, String ref) {
        PointsTransaction t = new PointsTransaction();
        ReflectionTestUtils.setField(t, "publicId", UUID.randomUUID());
        ReflectionTestUtils.setField(t, "transactionType", type);
        ReflectionTestUtils.setField(t, "balanceBucket", bucket);
        ReflectionTestUtils.setField(t, "points", points);
        ReflectionTestUtils.setField(t, "note", type + " " + ref);
        ReflectionTestUtils.setField(t, "referenceType", "order");
        ReflectionTestUtils.setField(t, "referenceId", ref);
        return t;
    }

    static WalletTransaction wallet(WalletTxnType type, String amount, String refType, String ref) {
        WalletTransaction t = new WalletTransaction();
        ReflectionTestUtils.setField(t, "publicId", UUID.randomUUID());
        ReflectionTestUtils.setField(t, "transactionType", type);
        ReflectionTestUtils.setField(t, "amount", new BigDecimal(amount));
        ReflectionTestUtils.setField(t, "note", "n");
        ReflectionTestUtils.setField(t, "referenceType", refType);
        ReflectionTestUtils.setField(t, "referenceId", ref);
        ReflectionTestUtils.setField(t, "createdAt", OffsetDateTime.now());
        return t;
    }

    @Test
    void releasedOrdersShowOnceAsEarnAndOpenOrdersAsPending() {
        // newest first: DM-2 delivered (release −pending/+available), DM-3 still pending, a redemption, DM-1 canceled
        List<PointsTxn> view = mapper.toPointsView(List.of(
                pts(PointsTxnType.RELEASE, "available", 120, "DM-2"),
                pts(PointsTxnType.RELEASE, "pending", -120, "DM-2"),
                pts(PointsTxnType.EARN, "pending", 80, "DM-3"),
                pts(PointsTxnType.REDEEM, "available", -500, "DM-4"),
                pts(PointsTxnType.CANCEL, "pending", -40, "DM-1"),
                pts(PointsTxnType.EARN, "pending", 120, "DM-2"),
                pts(PointsTxnType.EARN, "pending", 40, "DM-1"),
                pts(PointsTxnType.RESTORE, "available", 200, "DM-5")));
        assertThat(view).extracting(PointsTxn::type).containsExactly("earn", "pending", "redeem", "restore");
        assertThat(view).extracting(PointsTxn::status).containsExactly("available", "pending", "available", "available");
        assertThat(view.get(1).points()).isEqualTo(80);
        assertThat(view.get(0).ref()).isEqualTo("DM-2");
    }

    @Test
    void walletTypesUseTheApiVocabularyAndHideStaffKeys() {
        assertThat(mapper.toView(wallet(WalletTxnType.RESTORE, "12.00", "order", "DM-1")).type()).isEqualTo("credit");
        assertThat(mapper.toView(wallet(WalletTxnType.SPEND, "-5.00", "order", "DM-1")).ref()).isEqualTo("DM-1");
        var staff = mapper.toView(wallet(WalletTxnType.DEBIT, "-5.00", "staff", "idem-abc"));
        assertThat(staff.type()).isEqualTo("debit");
        assertThat(staff.ref()).isNull();
        assertThat(mapper.toAdminView(wallet(WalletTxnType.REFUND, "9.00", "refund", "RF-1")).type()).isEqualTo("refund");
    }
}
