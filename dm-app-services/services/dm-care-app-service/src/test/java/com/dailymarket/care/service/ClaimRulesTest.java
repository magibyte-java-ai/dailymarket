package com.dailymarket.care.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dailymarket.care.client.OrderClient;
import com.dailymarket.care.dto.CareDtos.ClaimItemRequest;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ClaimRulesTest {

    static final OffsetDateTime DELIVERED = OffsetDateTime.parse("2026-11-15T15:20:00+08:00");
    static final List<OrderClient.Item> ITEMS = List.of(
            new OrderClient.Item(11L, 1L, 1L, "Wild Grouper", 2, new BigDecimal("72.62")),
            new OrderClient.Item(12L, 3L, 3L, "Whole Sea Bass", 1, new BigDecimal("14.40")));

    static OrderClient.OrderView order(long customerId, String status, OffsetDateTime deliveredAt) {
        return new OrderClient.OrderView(1L, null, "DM-888801", customerId, status, null, deliveredAt, "card", null, ITEMS);
    }

    static List<ClaimItemRequest> pick(ClaimItemRequest... r) {
        return Arrays.asList(r);
    }

    static ApiException thrown(Runnable r) {
        try {
            r.run();
        } catch (ApiException e) {
            return e;
        }
        throw new AssertionError("expected an ApiException");
    }

    @Test
    void windowIsThreeDaysAfterDelivery() {
        assertThatCode(() -> ClaimRules.checkEligible(order(1, "delivered", DELIVERED), 1, DELIVERED.plusDays(3))).doesNotThrowAnyException();
        ApiException e = thrown(() -> ClaimRules.checkEligible(order(1, "delivered", DELIVERED), 1, DELIVERED.plusDays(3).plusSeconds(1)));
        assertThat(e.reason()).isEqualTo("WINDOW_CLOSED");
        assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT);
    }

    @Test
    void ownerAndDeliveredOnly() {
        assertThat(thrown(() -> ClaimRules.checkEligible(order(2, "delivered", DELIVERED), 1, DELIVERED)).reason()).isEqualTo("NOT_FOUND");
        ApiException e = thrown(() -> ClaimRules.checkEligible(order(1, "in_transit", null), 1, DELIVERED));
        assertThat(e.reason()).isEqualTo("NOT_DELIVERED");
        assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT);                     // 409 like the storefront mock
    }

    @Test
    void itemsAreProRataLinesOfTheOrder() {
        var lines = ClaimRules.items(order(1, "delivered", DELIVERED), pick(new ClaimItemRequest(0, 1, "Weight much lower than ordered")), Map.of());
        assertThat(lines.getFirst().getAmount()).isEqualByComparingTo("36.31");
        assertThat(lines.getFirst().getOrderItemId()).isEqualTo(11L);
        assertThat(lines.getFirst().getItemName()).isEqualTo("Wild Grouper");
    }

    @Test
    void itemProblemsAreReportedTogetherPerPickedItem() {
        ApiException e = thrown(() -> ClaimRules.items(order(1, "delivered", DELIVERED), pick(
                new ClaimItemRequest(5, 1, "Damaged or leaking"),          // not in the order
                new ClaimItemRequest(1, 2, "Damaged or leaking"),          // ordered 1
                new ClaimItemRequest(0, 1, "Too salty")), Map.of()));      // unknown reason
        assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(e.reason()).isEqualTo("ITEM_NOT_IN_ORDER");
        assertThat(e.fields()).containsEntry("items.0.index", "That item isn't part of this order")
                .containsEntry("items.1.qty", "Choose 1 to 1")
                .containsEntry("items.2.reason", "Choose a reason");
    }

    @Test
    void sameLineTwiceAndMissingValues() {
        ApiException twice = thrown(() -> ClaimRules.items(order(1, "delivered", DELIVERED),
                pick(new ClaimItemRequest(0, 1, "Damaged or leaking"), new ClaimItemRequest(0, 1, "Other")), Map.of()));
        assertThat(twice.fields()).containsOnlyKeys("items.1.index");
        ApiException missing = thrown(() -> ClaimRules.items(order(1, "delivered", DELIVERED),
                pick(new ClaimItemRequest(null, 1, "Other"), new ClaimItemRequest(1, null, "Other"), new ClaimItemRequest(0, 1, null)), Map.of()));
        assertThat(missing.fields()).containsOnlyKeys("items.0.index", "items.1.qty", "items.2.reason");
    }

    @Test
    void quantitiesAlreadyReportedAreSubtracted() {
        // line 0: 2 ordered, 1 already reported in an open/approved claim → 1 left
        assertThatCode(() -> ClaimRules.items(order(1, "delivered", DELIVERED), pick(new ClaimItemRequest(0, 1, "Other")), Map.of(0, 1)))
                .doesNotThrowAnyException();
        assertThat(thrown(() -> ClaimRules.items(order(1, "delivered", DELIVERED), pick(new ClaimItemRequest(0, 2, "Other")), Map.of(0, 1)))
                .fields()).containsEntry("items.0.qty", "Choose 1 to 1");
        assertThat(thrown(() -> ClaimRules.items(order(1, "delivered", DELIVERED), pick(new ClaimItemRequest(1, 1, "Other")), Map.of(1, 1)))
                .fields()).containsEntry("items.0.qty", "You already reported this item");
    }

    @Test
    void reasonsAreTheStorefrontLabels() {
        assertThat(ClaimRules.REASONS).containsExactly("Not fresh / spoiled", "Damaged or leaking", "Missing item", "Wrong item or cut",
                "Weight much lower than ordered", "Other");
    }

    @Test
    void photosAndNote() {
        assertThat(ClaimRules.photos(Arrays.asList("a", " ", null, "b", "a", "c", "d", "e", "f"))).containsExactly("a", "b", "c", "d", "e");
        assertThat(ClaimRules.photos(null)).isEmpty();
        assertThat(ClaimRules.note("  ")).isNull();
        assertThat(ClaimRules.note(" x ")).isEqualTo("x");
        assertThat(ClaimRules.note("y".repeat(1500))).hasSize(1000);
    }

    @Test
    void decisions() {
        BigDecimal claimed = new BigDecimal("50.71");
        var full = ClaimRules.decide("approved", null, null, claimed, "wallet");
        assertThat(full.amount()).isEqualByComparingTo("50.71");
        assertThat(full.destination()).isEqualTo("wallet");
        assertThat(full.eventDecision()).isEqualTo("approve");

        var zeroMeansClaimed = ClaimRules.decide("approved", BigDecimal.ZERO, "wallet", claimed, "wallet");
        assertThat(zeroMeansClaimed.amount()).isEqualByComparingTo("50.71");

        var partial = ClaimRules.decide("approve", new BigDecimal("20"), "original", claimed, "wallet");
        assertThat(partial.eventDecision()).isEqualTo("partial");
        assertThat(partial.settlement()).isEqualTo("original");

        // no "to": the customer's choice when it is original, else the wallet (replace → wallet)
        assertThat(ClaimRules.decide("approved", null, null, claimed, "original").destination()).isEqualTo("original");
        assertThat(ClaimRules.decide("approved", null, null, claimed, "replace").destination()).isEqualTo("wallet");

        var reject = ClaimRules.decide("rejected", new BigDecimal("5"), "wallet", claimed, "wallet");    // amount ignored
        assertThat(reject.approved()).isFalse();
        assertThat(reject.amount()).isEqualByComparingTo("0");
        assertThat(reject.settlement()).isEqualTo("none");

        assertThatThrownBy(() -> ClaimRules.decide("approved", new BigDecimal("60"), "wallet", claimed, "wallet"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("OVER_CLAIM");
        assertThatThrownBy(() -> ClaimRules.decide("approved", null, "replacement", claimed, "replace"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("SETTLEMENT_UNSUPPORTED");
        assertThatThrownBy(() -> ClaimRules.decide("approved", null, "cash", claimed, "wallet"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void ticketNumbers() {
        assertThat(ContactService.ticketNumber(java.time.LocalDate.of(2026, 11, 23), 42)).isEqualTo("CS-20261123-0042");
        assertThat(ContactService.ticketNumber(java.time.LocalDate.of(2026, 11, 23), 12345)).isEqualTo("CS-20261123-12345");
    }

    @Test
    void contactFieldsAreCheckedTogether() {
        ApiException e = thrown(() -> ContactService.validate("", "x", "short"));
        assertThat(e.fields()).containsEntry("name", "Enter your name").containsEntry("email", "Enter a valid email address")
                .containsEntry("message", "Write at least 10 characters.");
        assertThatCode(() -> ContactService.validate("Aina", "aina@example.com", "Do you deliver on Sunday?")).doesNotThrowAnyException();
    }

    @Test
    void adminTabCounts() {
        var counts = AdminClaimService.counts(List.of(new Object[] {"open", 2L}, new Object[] {"approved", 3L}));
        assertThat(counts).containsExactly(Map.entry("open", 2L), Map.entry("approved", 3L), Map.entry("rejected", 0L), Map.entry("all", 5L));
        assertThat(AdminClaimService.status(null)).isEqualTo("open");
        assertThat(AdminClaimService.status("all")).isEqualTo("all");
        assertThatThrownBy(() -> AdminClaimService.status("pending")).isInstanceOf(ApiException.class);
    }
}
