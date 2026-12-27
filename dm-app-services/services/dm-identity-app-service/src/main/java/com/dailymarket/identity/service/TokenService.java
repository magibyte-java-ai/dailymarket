package com.dailymarket.identity.service;

import com.dailymarket.identity.config.IdentityProperties;
import com.dailymarket.identity.config.JwtConfiguration.SigningKey;
import com.dailymarket.identity.domain.RefreshToken;
import com.dailymarket.identity.exception.IdentityExceptions;
import com.dailymarket.identity.repository.RefreshTokenRepository;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.SecurityProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Access tokens (RS256 JWT, ~15 min, claims as in {@link CurrentUser}) and rotating refresh tokens
 * (opaque, stored as sha256, one family per login; re-using a rotated token revokes the whole family).
 */
@Service
public class TokenService {

    private static final Logger log = LoggerFactory.getLogger(TokenService.class);

    public enum Kind { CUSTOMER, STAFF }

    /** Who the tokens are for. {@code id} = users.id (customers) or staff_members.id (staff). */
    public record Principal(Kind kind, Long id, UUID publicId, String name, List<String> roles, List<String> permissions) {}

    public record Issued(String accessToken, OffsetDateTime accessExpiresAt, String refreshToken, OffsetDateTime refreshExpiresAt) {}

    private final JwtEncoder encoder;
    private final SigningKey key;
    private final SecurityProperties.Jwt jwtConfig;
    private final IdentityProperties.Jwt ttl;
    private final RefreshTokenRepository refreshTokens;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public TokenService(JwtEncoder encoder, SigningKey key, SecurityProperties security, IdentityProperties props,
                        RefreshTokenRepository refreshTokens) {
        this(encoder, key, security.getJwt(), props.getJwt(), refreshTokens, Clock.systemUTC());
    }

    TokenService(JwtEncoder encoder, SigningKey key, SecurityProperties.Jwt jwtConfig, IdentityProperties.Jwt ttl,
                 RefreshTokenRepository refreshTokens, Clock clock) {
        this.encoder = encoder;
        this.key = key;
        this.jwtConfig = jwtConfig;
        this.ttl = ttl;
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    /** New access token + refresh token; {@code familyId} null starts a new login family. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Issued issue(Principal p, UUID familyId, String userAgent) {
        Instant now = clock.instant();
        Instant accessExp = now.plus(ttl.getAccessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtConfig.getIssuer())
                .audience(List.of(jwtConfig.getAudience()))
                .subject(String.valueOf(p.id()))
                .issuedAt(now)
                .notBefore(now)
                .expiresAt(accessExp)
                .id(UUID.randomUUID().toString())
                .claim(CurrentUser.Claims.PUBLIC_ID, p.publicId().toString())
                .claim(CurrentUser.Claims.NAME, p.name() == null ? "" : p.name())
                .claim(CurrentUser.Claims.ROLES, p.roles())
                .claim(CurrentUser.Claims.PERMISSIONS, p.permissions())
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(key.keyId()).type("JWT").build();
        String access = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        String refresh = Secrets.newToken();
        Duration refreshTtl = p.kind() == Kind.STAFF ? ttl.getStaffRefreshTtl() : ttl.getCustomerRefreshTtl();
        OffsetDateTime refreshExp = now.plus(refreshTtl).atOffset(ZoneOffset.UTC);
        refreshTokens.save(new RefreshToken(p.kind() == Kind.CUSTOMER ? p.id() : null, p.kind() == Kind.STAFF ? p.id() : null,
                familyId == null ? UUID.randomUUID() : familyId, Secrets.sha256(refresh), userAgent, refreshExp));
        return new Issued(access, accessExp.atOffset(ZoneOffset.UTC), refresh, refreshExp);
    }

    /**
     * Consumes a refresh token for rotation. A token that was already rotated or revoked means it leaked (or a race):
     * the whole family is revoked and the caller must log in again.
     */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = RuntimeException.class)
    public RefreshToken consume(String rawRefreshToken) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        RefreshToken token = refreshTokens.findByTokenHash(Secrets.sha256(rawRefreshToken))
                .orElseThrow(IdentityExceptions::invalidRefreshToken);
        if (token.getRevokedAt() != null) {
            int n = refreshTokens.revokeFamily(token.getFamilyId(), now);
            log.warn("Refresh token re-use in family {}: revoked {} token(s)", token.getFamilyId(), n);
            throw IdentityExceptions.invalidRefreshToken();
        }
        if (!token.getExpiresAt().isAfter(now)) throw IdentityExceptions.invalidRefreshToken();
        token.revoke(now);
        return token;
    }

    /** Logout of one device: revokes the family of this token if it belongs to the caller. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void revokeFamilyOf(String rawRefreshToken, Kind kind, Long ownerId) {
        refreshTokens.findByTokenHash(Secrets.sha256(rawRefreshToken))
                .filter(t -> kind == Kind.STAFF ? ownerId.equals(t.getStaffMemberId()) : ownerId.equals(t.getUserId()))
                .ifPresent(t -> refreshTokens.revokeFamily(t.getFamilyId(), OffsetDateTime.now(clock)));
    }

    /** Logout without a valid access token: revokes the family of this refresh token (unknown tokens are ignored). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void revokeFamily(String rawRefreshToken) {
        refreshTokens.findByTokenHash(Secrets.sha256(rawRefreshToken))
                .ifPresent(t -> refreshTokens.revokeFamily(t.getFamilyId(), OffsetDateTime.now(clock)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public int revokeAll(Kind kind, Long ownerId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        return kind == Kind.STAFF ? refreshTokens.revokeAllForStaff(ownerId, now) : refreshTokens.revokeAllForUser(ownerId, now);
    }
}
