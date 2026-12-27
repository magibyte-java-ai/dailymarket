package com.dailymarket.order.einvoice;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * LHDN MyInvois REST client (API v1.0):
 * <ul>
 *   <li>{@code POST {identityUrl}/connect/token} — OAuth 2.0 client credentials (scope InvoicingAPI); the token is
 *       cached until a minute before it expires. {@code onbehalfof: <TIN>} is sent when submitting as an intermediary;</li>
 *   <li>{@code POST {baseUrl}/api/v1.0/documentsubmissions} — {@code documents[{format: JSON, document: base64,
 *       documentHash: sha256 hex, codeNumber}]} → 202 {@code submissionUid, acceptedDocuments[{uuid}], rejectedDocuments};</li>
 *   <li>{@code GET {baseUrl}/api/v1.0/documents/{uuid}/details} → {@code status} (Submitted, Valid, Invalid, Cancelled),
 *       {@code longId} (for the public link {@code {portalUrl}/{uuid}/share/{longId}}) and validation results.</li>
 * </ul>
 * Sandbox: {@code preprod-api.myinvois.hasil.gov.my} (default); production: {@code api.myinvois.hasil.gov.my}.
 */
public class MyInvoisClient implements EinvoiceGateway {

    private final RestClient http;
    private final MyInvoisProperties props;
    private final Clock clock;
    private String token;
    private Instant tokenExpires = Instant.EPOCH;

    public MyInvoisClient(RestClient.Builder builder, MyInvoisProperties props, Clock clock) {
        this.http = builder.build();
        this.props = props;
        this.clock = clock;
    }

    synchronized String token() {
        if (token != null && clock.instant().isBefore(tokenExpires)) return token;
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", props.clientId());
        form.add("client_secret", props.clientSecret());
        form.add("grant_type", "client_credentials");
        form.add("scope", "InvoicingAPI");
        @SuppressWarnings("unchecked")
        Map<String, Object> res = http.post().uri(props.identityUrl() + "/connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(Map.class);
        if (res == null || res.get("access_token") == null) throw new IllegalStateException("MyInvois returned no access token");
        token = String.valueOf(res.get("access_token"));
        long expiresIn = res.get("expires_in") instanceof Number n ? n.longValue() : 3600;
        tokenExpires = clock.instant().plusSeconds(Math.max(60, expiresIn - 60));
        return token;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Submission submit(String orderNumber, String documentJson) {
        byte[] bytes = documentJson.getBytes(StandardCharsets.UTF_8);
        Map<String, Object> body = Map.of("documents", List.of(Map.of(
                "format", "JSON",
                "document", Base64.getEncoder().encodeToString(bytes),
                "documentHash", sha256(bytes),
                "codeNumber", orderNumber)));
        try {
            Map<String, Object> res = http.post().uri(props.baseUrl() + "/api/v1.0/documentsubmissions")
                    .headers(this::auth).contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(Map.class);
            if (res == null) return new Submission(false, null, null, "Empty response from MyInvois");
            List<Map<String, Object>> accepted = (List<Map<String, Object>>) res.getOrDefault("acceptedDocuments", List.of());
            List<Map<String, Object>> rejected = (List<Map<String, Object>>) res.getOrDefault("rejectedDocuments", List.of());
            String submissionUid = res.get("submissionUid") == null ? null : String.valueOf(res.get("submissionUid"));
            if (!accepted.isEmpty()) return new Submission(true, submissionUid, String.valueOf(accepted.getFirst().get("uuid")), null);
            String error = rejected.isEmpty() ? "Rejected by MyInvois" : String.valueOf(rejected.getFirst().get("error"));
            return new Submission(false, submissionUid, null, error);
        } catch (RestClientResponseException e) {
            return new Submission(false, null, null, "HTTP " + e.getStatusCode().value() + ": " + e.getResponseBodyAsString());
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public DocumentStatus status(String uuid) {
        Map<String, Object> res = http.get().uri(props.baseUrl() + "/api/v1.0/documents/{uuid}/details", uuid)
                .headers(this::auth).retrieve().body(Map.class);
        if (res == null) return new DocumentStatus("Submitted", null, null, null);
        String status = String.valueOf(res.getOrDefault("status", "Submitted"));
        String longId = res.get("longId") == null || String.valueOf(res.get("longId")).isBlank() ? null : String.valueOf(res.get("longId"));
        String link = longId == null ? null : props.portalUrl() + "/" + uuid + "/share/" + longId;
        Object results = res.get("validationResults");
        return new DocumentStatus(status, longId, link, "Invalid".equalsIgnoreCase(status) && results != null ? String.valueOf(results) : null);
    }

    private void auth(HttpHeaders h) {
        h.setBearerAuth(token());
        if (props.onBehalfOf() != null && !props.onBehalfOf().isBlank()) h.set("onbehalfof", props.onBehalfOf());
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
