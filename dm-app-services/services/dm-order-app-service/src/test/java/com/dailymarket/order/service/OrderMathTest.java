package com.dailymarket.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dailymarket.order.client.LoyaltyClient.Balances;
import com.dailymarket.order.client.PricingClient.QuoteResponse;
import com.dailymarket.order.domain.ItemOutcome;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.dto.AdminDtos.AdjustItem;
import com.dailymarket.order.service.AdjustmentCalculator.Line;
import com.dailymarket.order.service.AdjustmentCalculator.Result;
import com.dailymarket.order.service.TotalsCalculator.Breakdown;
import com.dailymarket.order.service.TotalsCalculator.WeighedLine;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Totals (chk_orders_total), weight hold, points and packing-adjustment arithmetic, checked against the sample orders. */
class OrderMathTest {

    private static BigDecimal m(String v) {
        return new BigDecimal(v);
    }

    private static QuoteResponse quote(String subtotal, String discount, String promo, String shipping, String sst,
                                       int points, String pointsAmount, String wallet, String total) {
        return new QuoteResponse("b9f6a1c2-3d4e-4f50-8a1b-2c3d4e5f6071", m(subtotal), m(discount), List.of(), m(promo),
                m(shipping), m(sst), m("0.05"), points, m(pointsAmount), m(wallet), m(total), null, true, null);
    }

    @Test
    void quoteMatchingTheFormulaIsAccepted() {
        // DM-888804: 48.90 − 4.89 + 15.00 − 5.00 points − 10.00 wallet = 44.01
        Breakdown b = TotalsCalculator.fromQuote(quote("48.90", "4.89", "0", "15.00", "0", 500, "5.00", "10.00", "44.01"));
        assertThat(b.total()).isEqualByComparingTo("44.01");
        assertThat(b.formulaTotal()).isEqualByComparingTo(b.total());
        assertThat(b.total().scale()).isEqualTo(2);
    }

    @Test
    void clampedTotalShrinksTheWalletPart() {
        Breakdown b = TotalsCalculator.fromQuote(quote("10.00", "0", "0", "0", "0", 0, "0", "15.00", "0"));
        assertThat(b.walletAmount()).isEqualByComparingTo("10.00");
        assertThat(b.formulaTotal()).isEqualByComparingTo("0.00");
    }

    @Test
    void inconsistentQuoteIsRefusedWith503() {
        assertThatThrownBy(() -> TotalsCalculator.fromQuote(quote("50.00", "0", "0", "8.00", "0", 0, "0", "0", "57.00")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).code().status().value()).isEqualTo(503));
    }

    @Test
    void weightHoldIsTenPercentOfWeighedLines() {
        // DM-888801: grouper 45.00 weighed + sea bass 28.80 not weighed → hold 4.50
        assertThat(TotalsCalculator.weightHold(List.of(new WeighedLine(m("45.00"), true), new WeighedLine(m("28.80"), false)), m("0.10")))
                .isEqualByComparingTo("4.50");
    }

    @Test
    void pointsToEarnIsWholeRinggit() {
        assertThat(TotalsCalculator.pointsToEarn(m("74.42"), 1)).isEqualTo(74);
        assertThat(TotalsCalculator.pointsToEarn(m("0.00"), 1)).isZero();
    }

    @Test
    void pointsRedemptionRespectsMinimumAndRatio() {
        Balances b = new Balances(m("15.00"), 1240, m("0.01"), 500, m("0.5"));
        var r = TotalsCalculator.redeemPoints(b, m("108.80"), true);
        assertThat(r.points()).isEqualTo(1240);
        assertThat(r.amount()).isEqualByComparingTo("12.40");
        assertThat(TotalsCalculator.redeemPoints(b, m("10.00"), true).points()).isEqualTo(500);   // 50% of RM10 = 500 points
        assertThat(TotalsCalculator.redeemPoints(b, m("8.00"), true).points()).isZero();          // 400 < minimum 500
        assertThat(TotalsCalculator.redeemPoints(b, m("100.00"), false).points()).isZero();
        assertThat(TotalsCalculator.redeemPoints(new Balances(m("0"), 400, m("0.01"), 500, m("0.5")), m("100"), true).points()).isZero();
        assertThat(TotalsCalculator.walletCap(b, true, m("10.00"), m("0"), m("0"))).isEqualByComparingTo("10.00");
    }

    @Test
    void weighedLineIsRepricedAndTheDifferenceRefunded() {
        // DM-888801: 480 g of a 500 g RM45.00 line → 43.20; total 74.42 → final 72.62
        List<Line> lines = List.of(new Line(0, 11L, m("45.00"), null, true, 500, "Wild Grouper"),
                new Line(1, 12L, m("28.80"), null, false, null, "Sea Bass"));
        Result r = AdjustmentCalculator.compute(lines, List.of(new AdjustItem(0, 480, "as-ordered", null), new AdjustItem(1, null, "as-ordered", null)),
                m("74.42"), m("74.42"), m("4.50"), PaymentMethod.FPX);
        assertThat(r.changes().get(0).finalLineTotal()).isEqualByComparingTo("43.20");
        assertThat(r.changes().get(0).delta()).isEqualByComparingTo("-1.80");
        assertThat(r.changes().get(1).delta()).isEqualByComparingTo("0.00");
        assertThat(r.finalTotal()).isEqualByComparingTo("72.62");
        assertThat(r.difference()).isEqualByComparingTo("-1.80");
        assertThat(r.settlement()).isEqualTo("refund");
        assertThat(Result.dbSettlement(PaymentMethod.FPX, m("-1.80"))).isEqualTo("refund");
    }

    @Test
    void heavierItemOnCardIsChargedFromTheHold() {
        List<Line> lines = List.of(new Line(0, 11L, m("45.00"), null, true, 500, "Wild Grouper"));
        Result r = AdjustmentCalculator.compute(lines, List.of(new AdjustItem(0, 540, "as-ordered", null)),
                m("53.00"), m("53.00"), m("4.50"), PaymentMethod.CARD);
        assertThat(r.finalTotal()).isEqualByComparingTo("56.60");
        assertThat(r.difference()).isEqualByComparingTo("3.60");
        assertThat(r.settlement()).isEqualTo("charge");
        assertThat(r.chargedFromHold()).isEqualByComparingTo("3.60");
        assertThat(Result.dbSettlement(PaymentMethod.CARD, m("3.60"))).isEqualTo("hold_capture");
    }

    @Test
    void unavailableAndSubstitutedItemsOnCod() {
        List<Line> lines = List.of(new Line(0, 1L, m("37.80"), null, false, null, "Herbal Chicken"),
                new Line(1, 2L, m("10.00"), null, false, null, "Kembung"));
        Result r = AdjustmentCalculator.compute(lines, List.of(new AdjustItem(0, null, "substituted", "Herbal Chicken (Large)"),
                new AdjustItem(1, null, "unavailable", null)), m("49.69"), m("49.69"), m("0"), PaymentMethod.COD);
        assertThat(r.changes().get(0).outcome()).isEqualTo(ItemOutcome.SUBSTITUTED);
        assertThat(r.changes().get(1).finalLineTotal()).isEqualByComparingTo("0.00");
        assertThat(r.finalTotal()).isEqualByComparingTo("39.69");
        assertThat(r.settlement()).isEqualTo("cod_amount");
    }

    @Test
    void readjustingComparesWithThePreviousFinal() {
        // already packed at 43.20 (final 72.62); re-weighed to 500 g → back to 74.42: +1.80
        List<Line> lines = List.of(new Line(0, 11L, m("45.00"), m("43.20"), true, 500, "Wild Grouper"),
                new Line(1, 12L, m("28.80"), m("28.80"), false, null, "Sea Bass"));
        Result r = AdjustmentCalculator.compute(lines, List.of(new AdjustItem(0, 500, "as-ordered", null)),
                m("74.42"), m("72.62"), m("4.50"), PaymentMethod.CARD);
        assertThat(r.finalTotal()).isEqualByComparingTo("74.42");
        assertThat(r.difference()).isEqualByComparingTo("1.80");
    }

    @Test
    void unnamedSubstituteIsASimilarItemAndUnknownLinesAreRefused() {
        List<Line> lines = List.of(new Line(0, 1L, m("10.00"), null, false, null, "X"));
        Result r = AdjustmentCalculator.compute(lines, List.of(new AdjustItem(0, null, "substituted", " ")),
                m("10"), m("10"), m("0"), PaymentMethod.FPX);
        assertThat(r.changes().getFirst().substituteName()).isEqualTo("Similar item");
        assertThat(r.changes().getFirst().note()).isEqualTo("Substituted with Similar item");
        assertThatThrownBy(() -> AdjustmentCalculator.compute(lines, List.of(new AdjustItem(5, null, "as-ordered", null)),
                m("10"), m("10"), m("0"), PaymentMethod.FPX))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void extraWeightIsTakenFromTheHoldForAnyOnlinePayment() {
        List<Line> lines = List.of(new Line(0, 1L, m("45.00"), null, true, 500, "Grouper"));
        for (PaymentMethod online : List.of(PaymentMethod.FPX, PaymentMethod.EWALLET, PaymentMethod.CARD)) {
            Result r = AdjustmentCalculator.compute(lines, List.of(new AdjustItem(0, 540, "as-ordered", null)),
                    m("53.00"), m("53.00"), m("4.50"), online);
            assertThat(r.chargedFromHold()).as(online.name()).isEqualByComparingTo("3.60");
            assertThat(r.settlement()).isEqualTo("charge");
        }
        Result cod = AdjustmentCalculator.compute(lines, List.of(new AdjustItem(0, 540, "as-ordered", null)),
                m("53.00"), m("53.00"), m("4.50"), PaymentMethod.COD);
        assertThat(cod.chargedFromHold()).isEqualByComparingTo("0");
        assertThat(cod.settlement()).isEqualTo("cod_amount");
    }
}