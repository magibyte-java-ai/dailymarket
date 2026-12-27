package com.dailymarket.notification.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** Request and response records of the notifications.* endpoints. */
public final class NotificationDtos {
    private NotificationDtos() {}

    /** A bell item: { id, type, title, body, link, orderId, at, read, channels }. */
    public record NotificationView(String id, String type, String title, String body, String link, String orderId,
                                   OffsetDateTime at, boolean read, List<String> channels) {}

    /** notifications.list returns the usual paged envelope plus meta.unread (the bell badge). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NotificationPage(List<NotificationView> data, Meta meta) {
        public record Meta(int page, int pageSize, long total, long unread) {}
    }

    /** notifications.read: { ids: ["…"], all: false } */
    public record MarkReadRequest(@Size(max = 200) List<@NotBlank String> ids, Boolean all) {}

    public record UnreadCount(long unread) {}

    /** notifications.prefs: { order: { email, sms, whatsapp, push }, promo: {…}, stock: {…} } */
    public record PreferencesRequest(@Valid ChannelSwitches order, @Valid ChannelSwitches promo, @Valid ChannelSwitches stock) {}

    public record ChannelSwitches(Boolean email, Boolean sms, Boolean whatsapp, Boolean push) {}

    /** notifications.prefs answer: the choices now in force for every type and channel. */
    public record Saved(boolean saved, Map<String, Map<String, Boolean>> prefs) {}

    /** notifications.send: { userId, type, template, channels, data } */
    public record SendRequest(
            @NotBlank(message = "Choose a customer") @Pattern(regexp = "^(usr_)?[0-9]{1,18}$", message = "Choose a customer")
            String userId,
            @NotBlank(message = "type must be order, promo, stock, wallet or review")
            @Pattern(regexp = "^(order|promo|stock|wallet|review)$", message = "type must be order, promo, stock, wallet or review")
            String type,
            @NotBlank(message = "Choose a template") @Size(max = 100) String template,
            @Size(max = 4, message = "Pick at least one channel")
            List<@Pattern(regexp = "^(push|email|sms|whatsapp)$", message = "Pick at least one channel") String> channels,
            Map<String, Object> data) {

        @JsonIgnore
        public long customerId() {
            return Long.parseLong(userId.startsWith("usr_") ? userId.substring(4) : userId);
        }
    }

    public record SendResult(boolean queued, List<String> ids) {}
}
