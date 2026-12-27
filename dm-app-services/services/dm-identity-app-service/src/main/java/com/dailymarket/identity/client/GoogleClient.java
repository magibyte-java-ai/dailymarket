package com.dailymarket.identity.client;

import com.dailymarket.identity.config.IdentityProperties;
import com.dailymarket.identity.exception.IdentityExceptions;
import com.dailymarket.identity.exception.IdentityExceptions.ProviderUnavailableException;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/**
 * Google sign-in.
 * <ul>
 *   <li>{@link #exchange}: the web app's authorization-code flow (redirect to Google, back with {@code ?code=}): the
 *   code is exchanged at Google's token endpoint with GOOGLE_CLIENT_ID / GOOGLE_CLIENT_SECRET for an ID token,
 *   which is then verified like below.</li>
 *   <li>{@link #verify}: an ID token (Google Identity Services / mobile SDK): RS256 signature against Google's JWKS
 *   (cached by Nimbus), issuer accounts.google.com, audience = GOOGLE_CLIENT_ID, expiry.</li>
 * </ul>
 */
@Component
public class GoogleClient {

    static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

    record TokenResponse(@JsonProperty("id_token") String idToken, String error) {}

    private final IdentityProperties.Google config;
    private final JwtDecoder decoder;
    private final RestClient http;

    public GoogleClient(IdentityProperties props, @Qualifier("social") SimpleClientHttpRequestFactory requestFactory,
                        @Qualifier("social") RestClient http) {
        this.config = props.getSocial().getGoogle();
        NimbusJwtDecoder d = NimbusJwtDecoder.withJwkSetUri(config.getJwkSetUri())
                .restOperations(new RestTemplate(requestFactory))
                .build();
        d.setJwtValidator(validator(config.getClientId()));
        this.decoder = d;
        this.http = http;
    }

    /** Authorization code (+ the redirect URI the browser used) to a verified profile. */
    @CircuitBreaker(name = "google")
    public SocialProfile exchange(String code, String redirectUri) {
        if (blank(config.getClientId()) || blank(config.getClientSecret())) {
            throw IdentityExceptions.providerNotConfigured("Google");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("client_id", config.getClientId());
        form.add("client_secret", config.getClientSecret());
        if (!blank(redirectUri)) form.add("redirect_uri", redirectUri);
        TokenResponse token;
        try {
            token = http.post().uri(config.getTokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(form)
                    .retrieve().body(TokenResponse.class);
        } catch (HttpClientErrorException e) {
            throw IdentityExceptions.invalidSocialToken("Google");   // invalid_grant: used, expired or wrong redirect
        } catch (ResourceAccessException e) {
            throw new ProviderUnavailableException("Google", e);
        }
        if (token == null || blank(token.idToken())) throw IdentityExceptions.invalidSocialToken("Google");
        return verify(token.idToken());
    }

    @CircuitBreaker(name = "google")
    public SocialProfile verify(String idToken) {
        if (blank(config.getClientId())) {
            throw IdentityExceptions.providerNotConfigured("Google");
        }
        Jwt jwt;
        try {
            jwt = decoder.decode(idToken);
        } catch (BadJwtException e) {
            throw IdentityExceptions.invalidSocialToken("Google");
        } catch (JwtException e) {
            throw new ProviderUnavailableException("Google", e);   // JWKS unreachable: counts towards the circuit breaker
        }
        Object verified = jwt.getClaim("email_verified");
        return new SocialProfile("google", jwt.getSubject(), jwt.getClaimAsString("email"),
                Boolean.TRUE.equals(verified) || "true".equals(String.valueOf(verified)), jwt.getClaimAsString("name"));
    }

    static OAuth2TokenValidator<Jwt> validator(String clientId) {
        // "iss" read as a string: Google may send "accounts.google.com", which is not a URL
        OAuth2TokenValidator<Jwt> issuer = jwt -> ISSUERS.contains(String.valueOf(jwt.getClaims().get("iss")))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Not issued by Google", null));
        OAuth2TokenValidator<Jwt> audience = jwt -> {
            List<String> aud = jwt.getAudience();
            return clientId != null && aud != null && aud.contains(clientId)
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Wrong audience", null));
        };
        return new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(), issuer, audience);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
