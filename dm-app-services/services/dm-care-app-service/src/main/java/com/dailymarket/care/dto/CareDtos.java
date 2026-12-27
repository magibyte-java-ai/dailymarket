package com.dailymarket.care.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Request and response records of dm-care-app-service. The contract is the storefront/admin frontend
 * (dm-app-web/src/features/account/types.ts Claim*, features/admin-ops/types.ts AdminClaim/ResolveClaim*,
 * features/content/types.ts ContactInput) and its MSW mocks (mocks/handlers/care.ts, admin-people.ts, content.ts).
 */
public final class CareDtos {

    private CareDtos() {}

    /** contact.send: name, e-mail (the contact_tickets CHECK), message of at least 10 characters once trimmed. */
    public record ContactRequest(
            @NotBlank(message = "Enter your name") @Size(max = 120, message = "Keep your name under 120 characters") String name,
            @NotNull(message = "Enter a valid email address") @Size(max = 254, message = "Enter a valid email address")
            @Pattern(regexp = "\\s*[^@\\s]+@[^@\\s]+\\.[^@\\s]+\\s*", message = "Enter a valid email address") String email,
            @NotNull(message = "Write at least 10 characters.") @Size(max = 4000, message = "Keep the message under 4000 characters")
            @Pattern(regexp = "(?s)\\s*\\S.{8,}\\S\\s*", message = "Write at least 10 characters.") String message) {}

    public record ContactResult(String ticketId) {}

    /** One picked order line. index/qty/reason are checked in ClaimRules so errors use the "items.<k>.<field>" keys. */
    public record ClaimItemRequest(Integer index, Integer qty, String reason) {}

    public record CreateClaimRequest(
            @NotEmpty(message = "Choose at least one item and a reason.") @Size(max = 50) List<@NotNull ClaimItemRequest> items,
            String note,
            @Size(max = 20, message = "Add up to 5 photos") List<String> photos,
            @NotNull(message = "Choose how we should fix it")
            @Pattern(regexp = "wallet|original|replace", message = "Choose how we should fix it") String resolution) {}

    public record ClaimItemView(int index, int qty, String reason, String name, BigDecimal amount) {}

    /** claims.create (201) and claims.mine items: the customer's view of a problem report. */
    public record ClaimView(String id, String orderId, String status, List<ClaimItemView> items, String note, List<String> photos,
                            String resolution, BigDecimal amount, BigDecimal refundAmount, String reply,
                            OffsetDateTime createdAt, OffsetDateTime resolvedAt) {}

    /** admin.claims.list items. */
    public record AdminClaim(String id, String orderId, String customer, String customerId, List<ClaimItemView> items, String note,
                             List<String> photos, String resolution, BigDecimal amount, String status, BigDecimal refundAmount,
                             String refundTo, String reply, OffsetDateTime resolvedAt, OffsetDateTime createdAt) {}

    /** admin.claims.list envelope: the platform's { data, meta } plus meta.counts for the Open/Approved/Rejected/All tabs. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ClaimPage(List<AdminClaim> data, Meta meta) {
        public record Meta(int page, int pageSize, long total, Map<String, Long> counts) {}
    }

    /**
     * decision: approved | rejected (frontend) or approve | partial | reject (event vocabulary).
     * amount: blank or 0 = the claimed amount. to / settlement: wallet | original (default: the customer's choice, wallet for replace).
     * note: optional message to the customer.
     */
    public record ResolveRequest(
            @NotBlank(message = "Decision is approved or rejected")
            @Pattern(regexp = "approved|approve|partial|rejected|reject", message = "Decision is approved or rejected") String decision,
            @DecimalMin(value = "0", message = "Enter the refund amount") BigDecimal amount,
            String to,
            String settlement,
            @Size(max = 2000, message = "Keep the message under 2000 characters") String note) {}

    public record RefundView(BigDecimal amount, String to, String status) {}

    public record ResolveResult(String id, String status, BigDecimal refundAmount, RefundView refund) {}

    public record PhotoUpload(String url, Integer width, Integer height) {}
}
