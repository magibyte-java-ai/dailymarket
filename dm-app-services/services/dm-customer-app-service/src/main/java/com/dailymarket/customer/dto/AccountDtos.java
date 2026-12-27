package com.dailymarket.customer.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import lombok.Builder;

/** Requests and responses of the shopper account endpoints (account.*, wishlist.*). */
public final class AccountDtos {
    private AccountDtos() {}

    /**
     * account.me: User (id, name, email, phone, lang, createdAt) + preferredAddressId, hasPassword, consents,
     * einvoiceProfile, notificationPrefs (+ displayName, substitution and location, which the storefront also uses).
     */
    @Builder
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MeResponse(
            String id, String name, String displayName, String email, String phone, String lang, OffsetDateTime createdAt,
            String substitution, String preferredAddressId, Boolean hasPassword, Location location, Consents consents,
            EinvoiceResponse einvoiceProfile, Map<String, Map<String, Boolean>> notificationPrefs) {}

    public record Location(String name, String area, String postcode) {}

    /** account.consents response and GET /me consents: pdpa is always true for a live account. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Consents(boolean pdpa, boolean marketing, OffsetDateTime at) {}

    /** account.update. name/lang are stored here; email, phone and password are forwarded to dm-identity-app-service. */
    public record UpdateMeRequest(
            String name,
            @Size(max = 60, message = "Display name should be up to 60 characters") String displayName,
            String lang,
            @Pattern(regexp = "similar|call|refund", message = "Substitution should be similar, call or refund") String substitution,
            String email,
            String phone,
            String currentPassword,
            String password) {}

    /** pdpa: false is refused (422 PDPA_REQUIRED): withdrawing PDPA consent means deleting the account. */
    public record ConsentsRequest(Boolean pdpa, Boolean marketing) {}

    /** account.cookies. Guests may send X-Device-Id (or deviceId) so the choice is kept server-side too. */
    public record CookieRequest(Boolean essential, Boolean analytics, Boolean marketing, UUID deviceId) {}

    /** { saved, essential: true, analytics, marketing, at } */
    public record CookieResponse(boolean saved, boolean essential, boolean analytics, boolean marketing, OffsetDateTime at) {}

    /** e-Invoice buyer profile. name, tin (LHDN format) and email are required; idNo and address are optional. */
    public record EinvoiceRequest(String name, String tin, String idNo, String email, String address) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record EinvoiceResponse(String name, String tin, String idNo, String email, String address) {}

    public record CardResponse(String id, String brand, String last4, String exp, @JsonProperty("default") boolean isDefault) {}

    /** account.export: status processing|ready; url and expiresAt once ready. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ExportResponse(String status, OffsetDateTime requestedAt, String url, OffsetDateTime expiresAt) {}

    public record DeleteAccountRequest(@Size(max = 500, message = "Keep the reason under 500 characters") String reason, String password) {}

    /** ordersAnonymised: the customer's orders at deletion (dm-order-app-service anonymises them from CustomerDeletedEvent). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record DeleteAccountResponse(boolean deleted, Integer ordersAnonymised) {}

    /** saved absent = toggle. */
    public record WishlistToggleRequest(Boolean saved) {}

    public record WishlistToggleResponse(String productId, boolean saved) {}

    /** The ProductSummary shape of the api-spec, filled from catalog's ProductSnapshot. */
    @Builder
    public record ProductSummary(
            String id, String name, String category, String subcategory, String image, BigDecimal price,
            BigDecimal compareAt, String unitLabel, BigDecimal pricePer100g, Boolean inStock, Boolean hasOptions,
            OffsetDateTime savedAt) {}

    /** GET /internal/customers/{customerId} (CONVENTIONS §4). location is null when none is set. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record InternalCustomer(Long customerId, String fullName, String email, String phone, String language, String status,
                                   InternalLocation location) {}

    /**
     * The chosen delivery location: postcode = location_postcode, label = location_name. dm_customer has no zone
     * column, so zoneId is not stored and always comes back null (dm-delivery-app-service derives it from the postcode).
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record InternalLocation(String postcode, String zoneId, String label) {}

    /** PUT /internal/customers/{customerId}/location. postcode and label both null clears the location. */
    public record LocationRequest(
            @Pattern(regexp = "^[0-9]{5}$", message = "Postcode should be 5 digits") String postcode,
            String zoneId,
            @Size(max = 120, message = "Keep the label under 120 characters") String label) {}
}
