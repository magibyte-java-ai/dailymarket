package com.dailymarket.notification.service.channel.whatsapp;

import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.service.channel.ChannelSender;
import com.dailymarket.notification.service.channel.DeliveryException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * WhatsApp through the Meta WhatsApp Cloud API ({@code POST /{version}/{phone-number-id}/messages}).
 * Business-initiated messages must use an approved template: when the template content has a
 * {@code provider_template} ("order_update" or "order_update:ms"), a template message is sent with the rendered body
 * as its single body parameter; otherwise a plain text message (only delivered inside the 24-hour service window).
 * NOTIFY_WHATSAPP_PROVIDER=whatsapp.
 */
public class WhatsAppSender implements ChannelSender {

    record SendResponse(List<MessageId> messages) {}

    record MessageId(String id) {}

    private final RestClient http;
    private final String phoneNumberId;

    /** {@code http} has the base URL (https://graph.facebook.com/v21.0) and the Bearer token. */
    public WhatsAppSender(RestClient http, String phoneNumberId) {
        this.http = http;
        this.phoneNumberId = phoneNumberId;
    }

    @Override
    public Channel channel() {
        return Channel.WHATSAPP;
    }

    @Override
    public String provider() {
        return "WhatsApp Cloud API";
    }

    @Override
    public String send(OutboundMessage m) {
        String to = digits(m.to());
        if (to == null) throw DeliveryException.permanent("Not a phone number");
        try {
            SendResponse res = http.post().uri("/{id}/messages", phoneNumberId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload(to, m))
                    .retrieve().body(SendResponse.class);
            if (res == null || res.messages() == null || res.messages().isEmpty()) {
                throw DeliveryException.temporary("WhatsApp returned no message id", null);
            }
            return res.messages().get(0).id();
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            String body = e.getResponseBodyAsString();
            throw new DeliveryException("WhatsApp " + status + ": " + (body.length() > 200 ? body.substring(0, 200) : body),
                    DeliveryException.retryableStatus(status), e);
        } catch (RestClientException e) {
            throw DeliveryException.temporary("WhatsApp unreachable: " + e.getMessage(), e);
        }
    }

    static Map<String, Object> payload(String to, OutboundMessage m) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("messaging_product", "whatsapp");
        p.put("recipient_type", "individual");
        p.put("to", to);
        String body = m.body() == null ? "" : m.body();
        String tpl = m.providerTemplate();
        if (tpl != null && !tpl.isBlank()) {
            String[] parts = tpl.split(":", 2);
            String lang = parts.length > 1 ? parts[1] : language(m.language());
            p.put("type", "template");
            p.put("template", Map.of(
                    "name", parts[0],
                    "language", Map.of("code", lang),
                    "components", List.of(Map.of("type", "body",
                            "parameters", List.of(Map.of("type", "text", "text", body))))));
        } else {
            String text = m.subject() != null && !m.subject().isBlank() && !body.startsWith(m.subject())
                    ? "*" + m.subject() + "*\n" + body : body;
            p.put("type", "text");
            p.put("text", Map.of("preview_url", false, "body", text));
        }
        return p;
    }

    /** WhatsApp language codes: en, ms, zh_CN. */
    static String language(String lang) {
        if (lang == null) return "en";
        return switch (lang) {
            case "zh" -> "zh_CN";
            case "ms" -> "ms";
            default -> "en";
        };
    }

    /** "+60 12-345 6789" / "0123456789" to "60123456789" (international, digits only). */
    static String digits(String raw) {
        if (raw == null) return null;
        String d = raw.replaceAll("[^0-9+]", "");
        if (d.startsWith("+")) d = d.substring(1);
        else if (d.startsWith("0")) d = "6" + d;
        return d.matches("^[1-9][0-9]{7,14}$") ? d : null;
    }
}
