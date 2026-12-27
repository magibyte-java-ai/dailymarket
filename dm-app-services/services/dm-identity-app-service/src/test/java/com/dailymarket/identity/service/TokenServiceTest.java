package com.dailymarket.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.identity.config.IdentityProperties;
import com.dailymarket.identity.config.JwtConfiguration;
import com.dailymarket.identity.config.JwtConfiguration.SigningKey;
import com.dailymarket.identity.domain.RefreshToken;
import com.dailymarket.identity.repository.RefreshTokenRepository;
import com.dailymarket.identity.service.TokenService.Kind;
import com.dailymarket.identity.service.TokenService.Principal;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.SecurityProperties;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class TokenServiceTest {

    IdentityProperties props = new IdentityProperties();
    SecurityProperties security = new SecurityProperties();
    RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
    SigningKey key;
    TokenService service;

    TokenServiceTest() throws Exception {
        props.getJwt().setAllowEphemeralKey(true);
        JwtConfiguration cfg = new JwtConfiguration();
        key = cfg.signingKey(props);
        service = new TokenService(cfg.jwtEncoder(key), key, security.getJwt(), props.getJwt(), repo, Clock.systemUTC());
        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void accessTokenHasThePlatformClaimsAndValidates() throws Exception {
        UUID uid = UUID.randomUUID();
        var issued = service.issue(new Principal(Kind.STAFF, 2L, uid, "Kumar S.", List.of("ADMIN"), List.of("orders")), null, "test");

        Jwt jwt = new JwtConfiguration().jwtDecoder(key, security).decode(issued.accessToken());
        CurrentUser user = CurrentUser.from(jwt);
        assertThat(user.userId()).isEqualTo(2L);
        assertThat(user.publicId()).isEqualTo(uid);
        assertThat(user.isAdmin()).isTrue();
        assertThat(user.permissions()).containsExactly("orders");
        assertThat(jwt.getAudience()).containsExactly("dm-api");
        assertThat(jwt.getExpiresAt()).isBefore(jwt.getIssuedAt().plusSeconds(15 * 60 + 1));
        assertThat(issued.refreshExpiresAt()).isAfter(OffsetDateTime.now().plusDays(6));
    }

    @Test
    void reusingARotatedRefreshTokenRevokesTheFamily() {
        UUID family = UUID.randomUUID();
        RefreshToken used = new RefreshToken(1L, null, family, Secrets.sha256("old"), null, OffsetDateTime.now(ZoneOffset.UTC).plusDays(1));
        used.revoke(OffsetDateTime.now(ZoneOffset.UTC));
        when(repo.findByTokenHash(any())).thenReturn(Optional.of(used));

        assertThatThrownBy(() -> service.consume("old")).isInstanceOf(ApiException.class);
        verify(repo).revokeFamily(eq(family), any());
    }

    @Test
    void consumingAValidTokenRevokesIt() {
        RefreshToken live = new RefreshToken(1L, null, UUID.randomUUID(), Secrets.sha256("live"), null, OffsetDateTime.now(ZoneOffset.UTC).plusDays(1));
        when(repo.findByTokenHash(any())).thenReturn(Optional.of(live));
        assertThat(service.consume("live").getRevokedAt()).isNotNull();
    }
}
