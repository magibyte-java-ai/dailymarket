package com.dailymarket.cart.client;

import java.math.BigDecimal;
import java.util.List;

/** Shapes of the other services' internal APIs (CONVENTIONS §4), as dm-cart-app-service reads them. */
public final class ClientModels {

    private ClientModels() {}

    // catalog
    public record ProductSnapshot(Long productId, String slug, String name, String image, String categorySlug,
                                  String subcategorySlug, Boolean soldByWeight, Boolean active,
                                  List<Variant> variants, List<OptionGroup> optionGroups) {
        public boolean weighed() {
            return Boolean.TRUE.equals(soldByWeight);
        }

        public boolean isActive() {
            return active == null || active;
        }
    }

    public record Variant(Long variantId, String code, String label, Integer grams, BigDecimal price, BigDecimal compareAt,
                          String sku, Boolean pricePoint) {}

    public record OptionGroup(String code, String label, String type, List<Choice> choices) {
        public boolean single() {
            return !"multi".equalsIgnoreCase(type);
        }
    }

    public record Choice(String code, String label, BigDecimal price) {}

    // inventory
    public record AvailabilityLine(Long productId, Long variantId, int quantity, Integer grams) {}

    public record Availability(Long productId, Long variantId, String unit, int available, boolean inStock, boolean low) {}

    // pricing
    /**
     * {@code shipping}: base fee of the chosen delivery method, or null when none is chosen yet; {@code freeOver}: that
     * method's free-delivery threshold (pricing applies it to subtotal − coupon discount).
     */
    public record QuoteRequest(Long customerId, String couponCode, BigDecimal shipping, int pointsUsed, BigDecimal pointsAmount,
                               BigDecimal walletAmount, boolean persist, List<QuoteLine> lines, BigDecimal freeOver) {

        public QuoteRequest(Long customerId, String couponCode, BigDecimal shipping, int pointsUsed, BigDecimal pointsAmount,
                            BigDecimal walletAmount, boolean persist, List<QuoteLine> lines) {
            this(customerId, couponCode, shipping, pointsUsed, pointsAmount, walletAmount, persist, lines, null);
        }
    }

    public record QuoteLine(Long productId, String productSlug, String categorySlug, Long variantId, int quantity,
                            BigDecimal unitPrice, BigDecimal optionsPrice, BigDecimal lineTotal) {}

    public record Quote(BigDecimal subtotal, BigDecimal discount, List<PromotionAmount> promotions, BigDecimal promoTotal,
                        BigDecimal shipping, BigDecimal shippingSaved, BigDecimal sst, BigDecimal taxRate, int pointsUsed,
                        BigDecimal pointsAmount, BigDecimal walletAmount, BigDecimal total, String couponCode,
                        Boolean couponValid, String couponMessage, String couponReason, Boolean couponApplied) {

        public Quote(BigDecimal subtotal, BigDecimal discount, List<PromotionAmount> promotions, BigDecimal promoTotal,
                     BigDecimal shipping, BigDecimal shippingSaved, BigDecimal sst, BigDecimal taxRate, int pointsUsed,
                     BigDecimal pointsAmount, BigDecimal walletAmount, BigDecimal total, String couponCode,
                     Boolean couponValid, String couponMessage, String couponReason) {
            this(subtotal, discount, promotions, promoTotal, shipping, shippingSaved, sst, taxRate, pointsUsed, pointsAmount,
                    walletAmount, total, couponCode, couponValid, couponMessage, couponReason, null);
        }
    }

    /** GET /promotions/automatic item (line badges). */
    public record AutomaticPromotion(String id, String name, String type, String category, List<String> categories,
                                     List<String> productIds) {}

    public record PromotionAmount(String id, String name, BigDecimal amount) {}

    public record CouponValidateRequest(String code, Long customerId, BigDecimal subtotal) {}

    public record CouponValidation(boolean valid, String code, String title, String label, String type, BigDecimal value,
                                   String reason, String message, BigDecimal min, Integer maxUses, Integer used,
                                   Integer remaining, String expiresAt) {}

    // delivery
    public record FeeRequest(Long customerId, String postcode, String method, BigDecimal subtotal) {}

    public record Fee(BigDecimal fee, BigDecimal freeOver, Boolean available, Boolean slotAvailable, Long zoneId, String reason) {}

    public record Location(String postcode, Long zoneId, String zoneName, String label) {}

    // loyalty
    public record Balances(BigDecimal walletBalance, Integer pointsAvailable, BigDecimal pointValue, Integer minPointsToRedeem,
                           BigDecimal maxRedeemRatio) {}
}
