package com.dailymarket.notification.service.channel.fcm;

import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.domain.DeviceToken;
import com.dailymarket.notification.repository.DeviceTokenRepository;
import com.dailymarket.notification.service.channel.ChannelSender;
import com.dailymarket.notification.service.channel.DeliveryException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Push through Firebase Cloud Messaging HTTP v1 ({@code POST /v1/projects/{id}/messages:send}), one request per
 * device. Devices FCM reports as gone (404 UNREGISTERED / 400 INVALID_ARGUMENT on the token) are deleted.
 * NOTIFY_PUSH_PROVIDER=fcm.
 */
public class FcmPushSender implements ChannelSender {

    private static final Logger log = LoggerFactory.getLogger(FcmPushSender.class);

    record SendResponse(String name) {}

    private final RestClient http;
    private final FcmAccessTokens tokens;
    private final String endpoint;
    private final DeviceTokenRepository devices;
    private final PushTokenCipher cipher;

    public FcmPushSender(RestClient http, FcmAccessTokens tokens, String apiBase, String projectId,
                         DeviceTokenRepository devices, PushTokenCipher cipher) {
        this.http = http;
        this.tokens = tokens;
        this.endpoint = apiBase + "/v1/projects/" + projectId + "/messages:send";
        this.devices = devices;
        this.cipher = cipher;
    }

    @Override
    public Channel channel() {
        return Channel.PUSH;
    }

    @Override
    public String provider() {
        return "FCM";
    }

    /** @return the FCM message names, comma separated. Succeeds when at least one device got it. */
    @Override
    public String send(OutboundMessage m) {
        List<Long> ids = m.deviceTokenIds() == null ? List.of() : m.deviceTokenIds();
        if (ids.isEmpty()) throw DeliveryException.permanent("No device");
        List<String> names = new ArrayList<>();
        DeliveryException last = null;
        for (DeviceToken d : devices.findAllById(ids)) {
            String token;
            try {
                token = cipher.open(d.getTokenEncrypted());
            } catch (IllegalArgumentException e) {
                log.warn("Device token {} can't be decrypted: skipped", d.getId());
                continue;
            }
            try {
                names.add(sendOne(token, m));
            } catch (DeliveryException e) {
                if (!e.isRetryable() && e.getMessage() != null && e.getMessage().contains("UNREGISTERED")) {
                    devices.deleteById(d.getId());
                    log.info("Device token {} is no longer registered with FCM: removed", d.getId());
                }
                last = e;
            }
        }
        if (!names.isEmpty()) return String.join(",", names);
        throw last != null ? last : DeliveryException.permanent("No usable device token");
    }

    String sendOne(String deviceToken, OutboundMessage m) {
        Map<String, Object> notification = new LinkedHashMap<>();
        notification.put("title", m.subject() == null ? "DailyMarket" : m.subject());
        notification.put("body", m.body() == null ? "" : m.body());
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("token", deviceToken);
        message.put("notification", notification);
        if (m.link() != null && !m.link().isBlank()) message.put("data", Map.of("link", m.link()));
        try {
            SendResponse res = http.post().uri(endpoint)
                    .header("Authorization", "Bearer " + tokens.token())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("message", message))
                    .retrieve().body(SendResponse.class);
            return res == null ? "fcm" : res.name();
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            String body = e.getResponseBodyAsString();
            boolean gone = status == 404 || body.contains("UNREGISTERED")
                    || (status == 400 && body.contains("registration token"));
            throw new DeliveryException("FCM " + status + (gone ? " UNREGISTERED" : "") + ": " + abbreviate(body),
                    !gone && DeliveryException.retryableStatus(status), e);
        } catch (RestClientException e) {
            throw DeliveryException.temporary("FCM unreachable: " + e.getMessage(), e);
        }
    }

    private static String abbreviate(String s) {
        return s == null ? "" : s.length() > 200 ? s.substring(0, 200) : s;
    }
}
