package com.dailymarket.platform.security;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code dm.security.*}
 *
 * <pre>
 * dm:
 *   security:
 *     public-paths:              # no token needed (guests). Optional "METHOD " prefix.
 *       - "GET /products/**"
 *       - "/cart/**"
 *     internal-token: ${DM_INTERNAL_TOKEN:}   # when set, /internal/** needs header X-Internal-Token
 *     jwt:
 *       issuer: https://auth.dailymarket.com.my
 *       audience: dm-api
 *       jwk-set-uri: http://dm-identity-app-service:8081/.well-known/jwks.json
 *       public-key:              # optional PEM; used instead of the JWKS (tests, offline dev)
 * </pre>
 */
@ConfigurationProperties(prefix = "dm.security")
public class SecurityProperties {

    private List<String> publicPaths = new ArrayList<>();
    private String internalToken = "";
    private final Jwt jwt = new Jwt();

    public List<String> getPublicPaths() {
        return publicPaths;
    }

    public void setPublicPaths(List<String> publicPaths) {
        this.publicPaths = publicPaths;
    }

    public String getInternalToken() {
        return internalToken;
    }

    public void setInternalToken(String internalToken) {
        this.internalToken = internalToken;
    }

    public Jwt getJwt() {
        return jwt;
    }

    public static class Jwt {
        private String issuer = "https://auth.dailymarket.com.my";
        private String audience = "dm-api";
        private String jwkSetUri = "http://localhost:8081/.well-known/jwks.json";
        private String publicKey = "";

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }

        public String getAudience() {
            return audience;
        }

        public void setAudience(String audience) {
            this.audience = audience;
        }

        public String getJwkSetUri() {
            return jwkSetUri;
        }

        public void setJwkSetUri(String jwkSetUri) {
            this.jwkSetUri = jwkSetUri;
        }

        public String getPublicKey() {
            return publicKey;
        }

        public void setPublicKey(String publicKey) {
            this.publicKey = publicKey;
        }
    }
}
