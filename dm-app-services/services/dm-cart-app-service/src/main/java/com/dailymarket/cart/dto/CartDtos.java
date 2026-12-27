package com.dailymarket.cart.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.Builder;

/** Requests and responses of dm-cart-app-service (shapes from prototype/js/api-spec.js: Cart, CartLine, Totals, Promo). */
public final class CartDtos {

    private CartDtos() {}

    // ------------------------------------------------------------------ requests

    public record AddItemRequest(@NotBlank @Size(max = 120) String productId, @Size(max = 60) String variantId,
                                 @NotNull @Min(1) @Max(99) Integer qty, @Size(max = 60) String cut,
                                 @Size(max = 10) List<@Size(max = 60) String> addons) {}

    public record UpdateItemRequest(@Min(0) @Max(99) Integer qty, @Size(max = 60) String variantId, @Size(max = 60) String cut,
                                    @Size(max = 10) List<@Size(max = 60) String> addons) {}

    public record SelectRequest(@Size(max = 200) List<String> keys, Boolean selected, Boolean all) {}

    public record SubstitutionRequest(@NotNull @Pattern(regexp = "similar|call|refund") String substitution) {}

    public record PromoRequest(@NotBlank @Size(max = 20) String code) {}

    public record RewardsRequest(Boolean usePoints, Boolean useWallet) {}

    // ------------------------------------------------------------------ responses

    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Cart(String id, List<CartLineView> lines, @JsonInclude(JsonInclude.Include.ALWAYS) String coupon,
                       String substitutionDefault, boolean usePoints, boolean useWallet,
                       @JsonInclude(JsonInclude.Include.ALWAYS) Totals totals, List<String> warnings, Instant updatedAt) {}

    /** {@code canEdit}: the product has options or several sizes, so the line can be edited on the product page. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ProductInfo(String id, String name, String image, String variantLabel, Integer maxQty, boolean canEdit) {}

    /** A chosen cut / add-on with its option group and price ("Cutting Type: Fillet +RM6.00"). */
    public record OptionTag(String label, String group, BigDecimal price) {}

    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CartLineView(String key, String productId, String variantId, String cut, List<String> addons, int qty,
                               boolean selected, BigDecimal unitPrice, BigDecimal optionsExtra, BigDecimal lineTotal,
                               boolean soldByWeight, Integer estGrams, String substitution, String promotion, Integer stock,
                               List<OptionTag> options, boolean available, String problem, ProductInfo product) {}

    public record PromotionAmount(String id, String name, BigDecimal amount) {}

    /**
     * {@code shipping} null = no delivery method chosen yet ("calculated at checkout"). {@code freeOver} /
     * {@code amountToFreeShipping}: free standard delivery progress (net = subtotal − coupon discount).
     * {@code weightHold}: extra 10% authorised on items sold by weight. {@code estimated}: pricing was unavailable.
     */
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Totals(int itemCount, BigDecimal subtotal, BigDecimal discount, List<PromotionAmount> promotions,
                         BigDecimal promoTotal, @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal shipping,
                         BigDecimal shippingSaved, BigDecimal sst,
                         BigDecimal taxRate, int pointsUsed, BigDecimal pointsAmount, BigDecimal walletAmount, BigDecimal total,
                         BigDecimal weightHold, Integer pointsToEarn, BigDecimal freeOver, BigDecimal amountToFreeShipping,
                         String currency, Boolean couponValid, String couponMessage, Boolean estimated) {}

    /** state: active | used | expired | upcoming; type: percent | fixed | shipping. */
    public record PromoView(String code, String title, String label, String type, BigDecimal value, BigDecimal min,
                            Integer maxUses, Integer used, Integer remaining, String expiresAt, String state) {}

    public record ApplyPromoResult(Cart cart, PromoView promo, String message) {}

    public record SubDefaultResult(String substitutionDefault, Cart cart) {}

    /** {@code usable}: points that can be spent (whole ringgit); {@code value}: RM per point; {@code min}: points needed. */
    public record PointsInfo(Integer balance, Integer usable, BigDecimal value, Integer min) {}

    public record WalletInfo(BigDecimal balance) {}

    public record RewardsResult(Totals totals, PointsInfo points, WalletInfo wallet, Cart cart) {}

    // ------------------------------------------------------------------ internal (GET /internal/carts/{cartId})

    public record LineOption(String group, String choice, BigDecimal price) {}

    @Builder
    public record InternalLine(String key, Long productId, String productSlug, Long variantId, String variantCode, String sku,
                               String name, String categorySlug, int qty, String cut, List<String> addons,
                               List<LineOption> options, BigDecimal unitPrice, BigDecimal optionsPrice, BigDecimal lineTotal,
                               boolean soldByWeight, Integer estGrams, String substitution, boolean available) {}

    public record InternalMeta(String couponCode, boolean usePoints, boolean useWallet, String substitutionDefault) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record InternalCart(String id, Long customerId, List<CartLineView> lines, String coupon, Totals totals,
                               List<String> warnings, Instant updatedAt, List<InternalLine> selectedLines, InternalMeta meta) {}
}
