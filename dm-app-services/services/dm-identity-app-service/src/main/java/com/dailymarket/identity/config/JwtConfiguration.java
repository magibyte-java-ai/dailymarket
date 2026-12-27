package com.dailymarket.identity.config;

import com.dailymarket.platform.security.PlatformSecurityConfiguration;
import com.dailymarket.platform.security.SecurityProperties;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * The RS256 signing key (env {@code DM_JWT_PRIVATE_KEY}, PKCS#8 PEM), the token encoder, the JWKS and the decoder
 * identity uses for its own tokens (same issuer/audience/expiry checks as every other service).
 */
@Configuration
@EnableConfigurationProperties(IdentityProperties.class)
public class JwtConfiguration {

    private static final Logger log = LoggerFactory.getLogger(JwtConfiguration.class);

    /** The signing key; {@link #publicJwks()} is what GET /.well-known/jwks.json serves. */
    public record SigningKey(RSAKey rsaKey) {
        public RSAPublicKey publicKey() {
            try {
                return rsaKey.toRSAPublicKey();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        public String keyId() {
            return rsaKey.getKeyID();
        }

        public JWKSet publicJwks() {
            return new JWKSet(rsaKey.toPublicJWK());
        }
    }

    @Bean
    public SigningKey signingKey(IdentityProperties props) throws Exception {
        String pem = props.getJwt().getPrivateKey();
        if (pem != null && !pem.isBlank()) {
            return new SigningKey(toJwk(parsePrivateKey(pem)));
        }
        if (!props.getJwt().isAllowEphemeralKey()) {
            throw new IllegalStateException("DM_JWT_PRIVATE_KEY (PKCS#8 PEM) is required to sign access tokens");
        }
        log.warn("DM_JWT_PRIVATE_KEY is not set: signing with an EPHEMERAL key (dev only). Tokens die with this process "
                + "and other services must use this instance's JWKS.");
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair pair = gen.generateKeyPair();
        return new SigningKey(toJwk((RSAPrivateCrtKey) pair.getPrivate()));
    }

    @Bean
    public JwtEncoder jwtEncoder(SigningKey key) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key.rsaKey())));
    }

    /** Replaces the platform decoder: identity validates its own tokens with its own public key (no JWKS round trip). */
    @Bean
    public JwtDecoder jwtDecoder(SigningKey key, SecurityProperties security) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(key.publicKey()).build();
        decoder.setJwtValidator(PlatformSecurityConfiguration.validator(security.getJwt()));
        return decoder;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Accepts a PEM ("-----BEGIN PRIVATE KEY-----…", newlines optional) or bare base64 PKCS#8. */
    public static RSAPrivateCrtKey parsePrivateKey(String pem) throws Exception {
        if (pem.contains("BEGIN RSA PRIVATE KEY")) {
            throw new IllegalStateException("DM_JWT_PRIVATE_KEY must be PKCS#8 (BEGIN PRIVATE KEY), not PKCS#1");
        }
        String base64 = pem.replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "").replace("\\n", "").replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(base64);
        return (RSAPrivateCrtKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    static RSAKey toJwk(RSAPrivateCrtKey privateKey) throws Exception {
        RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .keyIDFromThumbprint()
                .build();
    }
}
