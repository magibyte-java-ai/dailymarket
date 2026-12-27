package com.dailymarket.notification.service.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.domain.DeviceToken;
import com.dailymarket.notification.repository.DeviceTokenRepository;
import com.dailymarket.notification.service.channel.ChannelSender.OutboundMessage;
import com.dailymarket.notification.service.channel.fcm.FcmAccessTokens;
import com.dailymarket.notification.service.channel.fcm.FcmPushSender;
import com.dailymarket.notification.service.channel.fcm.PushTokenCipher;
import com.dailymarket.notification.service.channel.whatsapp.WhatsAppSender;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** FCM HTTP v1 and WhatsApp Cloud API adapters against a mocked HTTP server. */
class HttpSendersTest {

    static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    static String serviceAccountJson() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair kp = g.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\\n" + Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded()) + "\\n-----END PRIVATE KEY-----\\n";
        return "{\"type\":\"service_account\",\"project_id\":\"dm-test\",\"private_key_id\":\"k1\",\"private_key\":\"" + pem
                + "\",\"client_email\":\"fcm@dm-test.iam.gserviceaccount.com\",\"token_uri\":\"https://oauth2.example/token\"}";
    }

    static DeviceToken device(long id, byte[] sealed) {
        DeviceToken d = mock(DeviceToken.class);
        when(d.getId()).thenReturn(id);
        when(d.getTokenEncrypted()).thenReturn(sealed);
        return d;
    }

    @Test
    void fcmGetsAnOAuthTokenOnceAndSendsToEachDevice() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient http = builder.build();
        FcmAccessTokens tokens = FcmAccessTokens.fromServiceAccountJson(serviceAccountJson(), http,
                Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC));
        assertThat(tokens.projectId()).isEqualTo("dm-test");
        PushTokenCipher cipher = PushTokenCipher.fromBase64Key(KEY);
        DeviceTokenRepository devices = mock(DeviceTokenRepository.class);
        List<DeviceToken> both = List.of(device(5, cipher.seal("tok-a")), device(6, cipher.seal("tok-b")));
        when(devices.findAllById(List.of(5L, 6L))).thenReturn(both);

        server.expect(requestTo("https://oauth2.example/token")).andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer")))
                .andRespond(withSuccess("{\"access_token\":\"ya29.x\",\"expires_in\":3599}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://fcm.example/v1/projects/dm-test/messages:send"))
                .andExpect(header("Authorization", "Bearer ya29.x"))
                .andExpect(jsonPath("$.message.token").value("tok-a"))
                .andExpect(jsonPath("$.message.notification.title").value("Out for delivery"))
                .andExpect(jsonPath("$.message.data.link").value("/account/orders/DM-1"))
                .andRespond(withSuccess("{\"name\":\"projects/dm-test/messages/1\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://fcm.example/v1/projects/dm-test/messages:send"))
                .andExpect(header("Authorization", "Bearer ya29.x"))
                .andExpect(jsonPath("$.message.token").value("tok-b"))
                .andRespond(withSuccess("{\"name\":\"projects/dm-test/messages/2\"}", MediaType.APPLICATION_JSON));

        FcmPushSender sender = new FcmPushSender(http, tokens, "https://fcm.example", "dm-test", devices, cipher);
        String id = sender.send(new OutboundMessage(1L, Channel.PUSH, null, List.of(5L, 6L), "en", "Out for delivery",
                "Order DM-1 is on the way.", null, "/account/orders/DM-1"));

        assertThat(id).isEqualTo("projects/dm-test/messages/1,projects/dm-test/messages/2");
        server.verify();
    }

    @Test
    void fcmRemovesUnregisteredDevices() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient http = builder.build();
        FcmAccessTokens tokens = FcmAccessTokens.fromServiceAccountJson(serviceAccountJson(), http, Clock.systemUTC());
        PushTokenCipher cipher = PushTokenCipher.fromBase64Key(KEY);
        DeviceTokenRepository devices = mock(DeviceTokenRepository.class);
        List<DeviceToken> one = List.of(device(7, cipher.seal("gone")));
        when(devices.findAllById(List.of(7L))).thenReturn(one);
        server.expect(requestTo("https://oauth2.example/token"))
                .andRespond(withSuccess("{\"access_token\":\"t\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://fcm.example/v1/projects/dm-test/messages:send"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}"));

        FcmPushSender sender = new FcmPushSender(http, tokens, "https://fcm.example", "dm-test", devices, cipher);
        assertThatThrownBy(() -> sender.send(new OutboundMessage(1L, Channel.PUSH, null, List.of(7L), "en", "t", "b", null, null)))
                .isInstanceOfSatisfying(DeliveryException.class, e -> assertThat(e.isRetryable()).isFalse());
        verify(devices).deleteById(7L);
    }

    @Test
    void pushTokenCipherRoundTrips() {
        PushTokenCipher c = PushTokenCipher.fromBase64Key(KEY);
        byte[] sealed = c.seal("fcm-token");
        assertThat(c.open(sealed)).isEqualTo("fcm-token");
        assertThat(sealed).isNotEqualTo(c.seal("fcm-token"));   // random IV
    }

    @Test
    void whatsappSendsTemplateMessages() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://graph.example/v21.0");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://graph.example/v21.0/12345/messages")).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.messaging_product").value("whatsapp"))
                .andExpect(jsonPath("$.to").value("60123456789"))
                .andExpect(jsonPath("$.type").value("template"))
                .andExpect(jsonPath("$.template.name").value("order_update"))
                .andExpect(jsonPath("$.template.language.code").value("ms"))
                .andExpect(jsonPath("$.template.components[0].parameters[0].text").value("Pesanan DM-1 dalam perjalanan."))
                .andRespond(withSuccess("{\"messages\":[{\"id\":\"wamid.ABC\"}]}", MediaType.APPLICATION_JSON));

        String id = new WhatsAppSender(builder.build(), "12345").send(new OutboundMessage(1L, Channel.WHATSAPP, "+60 12-345 6789",
                null, "ms", "Dalam perjalanan", "Pesanan DM-1 dalam perjalanan.", "order_update", null));

        assertThat(id).isEqualTo("wamid.ABC");
        server.verify();
    }

    @Test
    void whatsappTextMessageAndErrors() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://graph.example/v21.0");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://graph.example/v21.0/12345/messages"))
                .andExpect(jsonPath("$.type").value("text"))
                .andExpect(jsonPath("$.text.body").value("*Delivered*\nOrder DM-1 was delivered."))
                .andRespond(withSuccess("{\"messages\":[{\"id\":\"wamid.T\"}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://graph.example/v21.0/12345/messages"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Recipient phone number not in allowed list\"}}"));
        server.expect(requestTo("https://graph.example/v21.0/12345/messages"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        WhatsAppSender sender = new WhatsAppSender(builder.build(), "12345");
        OutboundMessage m = new OutboundMessage(1L, Channel.WHATSAPP, "0123456789", null, "en", "Delivered", "Order DM-1 was delivered.", null, null);

        assertThat(sender.send(m)).isEqualTo("wamid.T");
        assertThatThrownBy(() -> sender.send(m)).isInstanceOfSatisfying(DeliveryException.class, e -> assertThat(e.isRetryable()).isFalse());
        assertThatThrownBy(() -> sender.send(m)).isInstanceOfSatisfying(DeliveryException.class, e -> assertThat(e.isRetryable()).isTrue());
        server.verify();
    }
}
