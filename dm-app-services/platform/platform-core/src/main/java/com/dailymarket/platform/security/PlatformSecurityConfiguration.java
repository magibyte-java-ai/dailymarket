package com.dailymarket.platform.security;

import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.error.ProblemDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Every servlet service is an OAuth2 resource server: it validates the RS256 access token issued by
 * dm-identity-app-service (signature via JWKS, issuer, audience, expiry) even though the gateway already did,
 * so a request that bypasses the gateway gets no further (zero trust).
 *
 * <p>Rules: actuator health/info/prometheus, OpenAPI docs, GraphQL (secured per field), the configured
 * {@code dm.security.public-paths} and {@code /internal/**} (guarded by {@link InternalTokenFilter}) are open;
 * everything else needs a valid token. Role checks are done with {@code @PreAuthorize} on controllers.
 */
@AutoConfiguration(before = {SecurityAutoConfiguration.class, ManagementWebSecurityAutoConfiguration.class,
        OAuth2ResourceServerAutoConfiguration.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(SecurityProperties.class)
@EnableMethodSecurity
public class PlatformSecurityConfiguration {

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain dmSecurityFilterChain(HttpSecurity http, SecurityProperties props, ObjectMapper mapper,
                                                     JwtAuthenticationConverter jwtAuthenticationConverter) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)            // stateless bearer-token API, no cookies
            .cors(AbstractHttpConfigurer::disable)            // CORS is handled once, at the gateway
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(new InternalTokenFilter(props.getInternalToken(), mapper), BasicAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> {
                auth.requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll();
                auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                auth.requestMatchers("/.well-known/**", "/error", "/graphql", "/graphiql/**").permitAll();
                auth.requestMatchers("/internal/**").permitAll();
                for (String path : props.getPublicPaths()) {
                    auth.requestMatchers(matcher(path)).permitAll();
                }
                auth.anyRequest().authenticated();
            })
            .oauth2ResourceServer(rs -> rs
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                .authenticationEntryPoint((req, res, ex) -> writeProblem(res, mapper,
                        ProblemDetails.of(ErrorCode.UNAUTHENTICATED, "UNAUTHENTICATED", "Please log in to continue", null))))
            .exceptionHandling(eh -> eh
                .authenticationEntryPoint((req, res, ex) -> writeProblem(res, mapper,
                        ProblemDetails.of(ErrorCode.UNAUTHENTICATED, "UNAUTHENTICATED", "Please log in to continue", null)))
                .accessDeniedHandler((req, res, ex) -> writeProblem(res, mapper,
                        ProblemDetails.of(ErrorCode.FORBIDDEN, "FORBIDDEN", "You don't have permission to do this", null))));
        return http.build();
    }

    /** roles claim → ROLE_*; perms claim → plain authorities (for hasAuthority('orders.write')). */
    @Bean
    @ConditionalOnMissingBean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(PlatformSecurityConfiguration::authorities);
        return converter;
    }

    static Collection<GrantedAuthority> authorities(Jwt jwt) {
        List<GrantedAuthority> out = new ArrayList<>();
        List<String> roles = jwt.getClaimAsStringList(CurrentUser.Claims.ROLES);
        if (roles != null) roles.forEach(r -> out.add(new SimpleGrantedAuthority("ROLE_" + r)));
        List<String> perms = jwt.getClaimAsStringList(CurrentUser.Claims.PERMISSIONS);
        if (perms != null) perms.forEach(p -> out.add(new SimpleGrantedAuthority(p)));
        return out;
    }

    /** Validates issuer, audience and expiry. Uses the configured PEM public key if set, otherwise the JWKS. */
    @Bean
    @ConditionalOnMissingBean
    public JwtDecoder jwtDecoder(SecurityProperties props) throws Exception {
        SecurityProperties.Jwt cfg = props.getJwt();
        NimbusJwtDecoder decoder = cfg.getPublicKey() != null && !cfg.getPublicKey().isBlank()
                ? NimbusJwtDecoder.withPublicKey(parsePublicKey(cfg.getPublicKey())).build()
                : NimbusJwtDecoder.withJwkSetUri(cfg.getJwkSetUri()).build();
        decoder.setJwtValidator(validator(cfg));
        return decoder;
    }

    public static OAuth2TokenValidator<Jwt> validator(SecurityProperties.Jwt cfg) {
        OAuth2TokenValidator<Jwt> audience = jwt -> jwt.getAudience() != null && jwt.getAudience().contains(cfg.getAudience())
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Wrong audience", null));
        return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(cfg.getIssuer()), audience);
    }

    /** Accepts a PEM ("-----BEGIN PUBLIC KEY-----…") or bare base64 X.509 key. */
    public static RSAPublicKey parsePublicKey(String pem) throws Exception {
        String base64 = pem.replaceAll("-----(BEGIN|END) PUBLIC KEY-----", "").replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(base64);
        return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
    }

    /** "GET /products/**" or "/cart/**". */
    private static RequestMatcher matcher(String spec) {
        String s = spec.trim();
        int space = s.indexOf(' ');
        if (space > 0) {
            HttpMethod method = HttpMethod.valueOf(s.substring(0, space).toUpperCase());
            return PathPatternRequestMatcher.withDefaults().matcher(method, s.substring(space + 1).trim());
        }
        return PathPatternRequestMatcher.withDefaults().matcher(s);
    }

    static void writeProblem(HttpServletResponse res, ObjectMapper mapper, ProblemDetail pd) throws IOException {
        res.setStatus(pd.getStatus());
        res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        mapper.writeValue(res.getOutputStream(), pd);
    }
}
