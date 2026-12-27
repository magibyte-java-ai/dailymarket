package com.dailymarket.customer.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.web.ApiResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * dm-identity-app-service owns e-mail, mobile and password. Calls:
 * <ul>
 *   <li>{@code PATCH /internal/users/{id}/status} (exists) — block/unblock;</li>
 *   <li>{@code POST /internal/users/lookup} {ids} → [UserContact] — read path, degrades to "unknown";</li>
 *   <li>{@code GET /internal/users/by-email?email=} → UserContact — admin search, degrades to "no match";</li>
 *   <li>{@code PATCH /internal/users/{id}/credentials} {email?, phone?, currentPassword?, password?} → UserContact —
 *       write path; identity's 4xx (403 WRONG_PASSWORD, 409 EMAIL_TAKEN / PHONE_TAKEN) pass through unchanged;</li>
 *   <li>{@code POST /internal/users/{id}/password/verify} {password} → 204 | 403 WRONG_PASSWORD — before deletion.</li>
 * </ul>
 * The last four are contracts dm-customer-app-service needs from dm-identity-app-service (see the service report); until identity
 * serves them the reads degrade and the writes answer 503.
 */
@Component
public class IdentityClient {

    private static final Logger log = LoggerFactory.getLogger(IdentityClient.class);

    private final RestClient http;

    public IdentityClient(ServiceClients clients) {
        this.http = clients.forService("identity");
    }

    /** What identity knows about a user that the customer pages show. */
    public record UserContact(Long userId, String email, String phone, Boolean hasPassword, OffsetDateTime lastLoginAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CredentialsChange(String email, String phone, String currentPassword, String password) {}

    /** PATCH /internal/users/{userId}/status { status: active|blocked } → 204. */
    @CircuitBreaker(name = "identity")
    @Retry(name = "identity")
    public void updateStatus(Long userId, String status) {
        http.patch().uri("/internal/users/{id}/status", userId)
                .body(Map.of("status", status))
                .retrieve()
                .toBodilessEntity();
    }

    @CircuitBreaker(name = "identity", fallbackMethod = "noContacts")
    @Retry(name = "identity")
    public Map<Long, UserContact> lookup(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        ApiResponse<List<UserContact>> res = http.post().uri("/internal/users/lookup").body(Map.of("ids", ids))
                .retrieve().body(new ParameterizedTypeReference<ApiResponse<List<UserContact>>>() {});
        if (res == null || res.data() == null) return Map.of();
        return res.data().stream().filter(c -> c.userId() != null)
                .collect(Collectors.toMap(UserContact::userId, Function.identity(), (a, b) -> a));
    }

    @SuppressWarnings("unused")
    private Map<Long, UserContact> noContacts(Collection<Long> ids, Throwable t) {
        log.debug("identity lookup unavailable: {}", t.toString());
        return Map.of();
    }

    @CircuitBreaker(name = "identity", fallbackMethod = "noUser")
    public Optional<UserContact> byEmail(String email) {
        ApiResponse<UserContact> res = http.get().uri(b -> b.path("/internal/users/by-email").queryParam("email", email).build())
                .retrieve().body(new ParameterizedTypeReference<ApiResponse<UserContact>>() {});
        return Optional.ofNullable(res == null ? null : res.data());
    }

    @SuppressWarnings("unused")
    private Optional<UserContact> noUser(String email, Throwable t) {
        return Optional.empty();
    }

    /** Write path: no fallback. A missing endpoint (404 without a reason) means identity can't do it yet → 503. */
    @CircuitBreaker(name = "identity")
    public UserContact updateCredentials(Long userId, CredentialsChange change) {
        try {
            ApiResponse<UserContact> res = http.patch().uri("/internal/users/{id}/credentials", userId).body(change)
                    .retrieve().body(new ParameterizedTypeReference<ApiResponse<UserContact>>() {});
            return res == null ? null : res.data();
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.MethodNotAllowed e) {
            throw ApiException.unavailable("Sign-in settings");
        }
    }

    /** 204 when the password matches (or the user has none); identity answers 403 WRONG_PASSWORD otherwise. */
    @CircuitBreaker(name = "identity")
    public void verifyPassword(Long userId, String password) {
        try {
            http.post().uri("/internal/users/{id}/password/verify", userId)
                    .body(password == null ? Map.of() : Map.of("password", password))
                    .retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.MethodNotAllowed e) {
            throw ApiException.unavailable("Sign-in settings");
        }
    }
}
