package com.dailymarket.notification.service.channel.fcm;

import com.dailymarket.notification.service.channel.DeliveryException;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * OAuth 2.0 access tokens for FCM HTTP v1 from a Google service account (the "JWT bearer" grant, RFC 7523):
 * a JWT signed RS256 with the account's private key (iss = client_email, scope firebase.messaging, aud = token_uri)
 * is exchanged at token_uri. Tokens are cached until a minute before they expire.
 */
public class FcmAccessTokens {

    static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
    static final String GRANT = "urn:ietf:params:oauth:grant-type:jwt-bearer";

    record TokenResponse(@JsonProperty("access_token") String accessToken, @JsonProperty("expires_in") Long expiresIn) {}

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String clientEmail;
    private final PrivateKey privateKey;
    private final String privateKeyId;
    private final String tokenUri;
    private final String projectId;
    private final RestClient http;
    private final Clock clock;

    private String cached;
    private Instant cachedUntil = Instant.EPOCH;

    FcmAccessTokens(String clientEmail, PrivateKey privateKey, String privateKeyId, String tokenUri, String projectId,
                    RestClient http, Clock clock) {
        this.clientEmail = clientEmail;
        this.privateKey = privateKey;
        this.privateKeyId = privateKeyId;
        this.tokenUri = tokenUri;
        this.projectId = projectId;
        this.http = http;
        this.clock = clock;
    }

    public static FcmAccessTokens fromServiceAccountJson(String json, RestClient http, Clock clock) {
        try {
            JsonNode n = JSON.readTree(json);
            String email = n.path("client_email").asText(null);
            String pem = n.path("private_key").asText(null);
            if (email == null || pem == null) throw new IllegalStateException("The FCM service account JSON needs client_email and private_key");
            String tokenUri = n.path("token_uri").asText("https://oauth2.googleapis.com/token");
            return new FcmAccessTokens(email, parsePrivateKey(pem), n.path("private_key_id").asText(null), tokenUri,
                    n.path("project_id").asText(null), http, clock);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Unreadable FCM service account JSON: " + e.getMessage(), e);
        }
    }

    public String projectId() {
        return projectId;
    }

    /** A valid access token (cached). */
    public synchronized String token() {
        Instant now = clock.instant();
        if (cached != null && now.isBefore(cachedUntil)) return cached;
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", GRANT);
        form.add("assertion", assertion(now));
        TokenResponse res;
        try {
            res = http.post().uri(tokenUri).contentType(MediaType.APPLICATION_FORM_URLENCODED).accept(MediaType.APPLICATION_JSON)
                    .body(form).retrieve().body(TokenResponse.class);
        } catch (RestClientResponseException e) {
            // 400/401: the key was revoked or the account is wrong; nothing will work until config changes
            throw new DeliveryException("FCM OAuth " + e.getStatusCode().value(), DeliveryException.retryableStatus(e.getStatusCode().value()), e);
        } catch (RestClientException e) {
            throw DeliveryException.temporary("FCM OAuth unreachable: " + e.getMessage(), e);
        }
        if (res == null || res.accessToken() == null) throw DeliveryException.temporary("FCM OAuth returned no token", null);
        long ttl = res.expiresIn() == null ? 3600 : res.expiresIn();
        cached = res.accessToken();
        cachedUntil = now.plusSeconds(Math.max(30, ttl - 60));
        return cached;
    }

    /** The signed JWT assertion (header.payload.signature, base64url). */
    String assertion(Instant now) {
        try {
            Map<String, Object> header = new LinkedHashMap<>();
            header.put("alg", "RS256");
            header.put("typ", "JWT");
            if (privateKeyId != null) header.put("kid", privateKeyId);
            Map<String, Object> claims = new LinkedHashMap<>();
            claims.put("iss", clientEmail);
            claims.put("scope", SCOPE);
            claims.put("aud", tokenUri);
            claims.put("iat", now.getEpochSecond());
            claims.put("exp", now.getEpochSecond() + 3600);
            Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
            String signingInput = b64.encodeToString(JSON.writeValueAsBytes(header)) + "." + b64.encodeToString(JSON.writeValueAsBytes(claims));
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initSign(privateKey);
            s.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signingInput + "." + b64.encodeToString(s.sign());
        } catch (Exception e) {
            throw new IllegalStateException("Could not sign the FCM OAuth assertion", e);
        }
    }

    static PrivateKey parsePrivateKey(String pem) throws Exception {
        String base64 = pem.replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "").replace("\\n", "").replaceAll("\\s", "");
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }
}
