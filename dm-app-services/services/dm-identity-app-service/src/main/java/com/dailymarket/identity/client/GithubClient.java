package com.dailymarket.identity.client;

import com.dailymarket.identity.config.IdentityProperties;
import com.dailymarket.identity.exception.IdentityExceptions;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * GitHub OAuth web flow: exchange the authorisation code for an access token, then read /user and /user/emails
 * (the primary verified e-mail is what links the account).
 */
@Component
public class GithubClient {

    record TokenResponse(@JsonProperty("access_token") String accessToken, String error,
                         @JsonProperty("error_description") String errorDescription) {}

    record GithubUser(Long id, String login, String name, String email) {}

    record GithubEmail(String email, boolean primary, boolean verified) {}

    private final IdentityProperties.Github config;
    private final RestClient http;

    public GithubClient(IdentityProperties props, @Qualifier("social") RestClient http) {
        this.config = props.getSocial().getGithub();
        this.http = http;
    }

    @CircuitBreaker(name = "github")
    public SocialProfile exchange(String code, String redirectUri) {
        if (blank(config.getClientId()) || blank(config.getClientSecret())) {
            throw IdentityExceptions.providerNotConfigured("GitHub");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", config.getClientId());
        form.add("client_secret", config.getClientSecret());
        form.add("code", code);
        if (!blank(redirectUri)) form.add("redirect_uri", redirectUri);
        TokenResponse token = http.post().uri(config.getTokenUri())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(form)
                .retrieve().body(TokenResponse.class);
        if (token == null || blank(token.accessToken())) {
            throw IdentityExceptions.invalidSocialToken("GitHub");   // bad_verification_code, expired code…
        }
        GithubUser user = http.get().uri(config.getApiBase() + "/user")
                .header("Authorization", "Bearer " + token.accessToken())
                .accept(MediaType.valueOf("application/vnd.github+json"))
                .retrieve().body(GithubUser.class);
        List<GithubEmail> emails = http.get().uri(config.getApiBase() + "/user/emails")
                .header("Authorization", "Bearer " + token.accessToken())
                .accept(MediaType.valueOf("application/vnd.github+json"))
                .retrieve().body(new ParameterizedTypeReference<List<GithubEmail>>() {});
        if (user == null || user.id() == null) throw IdentityExceptions.invalidSocialToken("GitHub");
        GithubEmail primary = emails == null ? null
                : emails.stream().filter(e -> e.primary() && e.verified()).findFirst()
                        .orElse(emails.stream().filter(GithubEmail::verified).findFirst().orElse(null));
        return new SocialProfile("github", String.valueOf(user.id()), primary == null ? null : primary.email(),
                primary != null, user.name() != null ? user.name() : user.login());
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
