package com.dailymarket.platform.security;

import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.error.ProblemDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Service-to-service endpoints live under {@code /internal/**}. The gateway never routes them, and in Kubernetes
 * a NetworkPolicy limits who can reach them. When {@code dm.security.internal-token} is set (staging, prod) callers
 * must also send it in {@code X-Internal-Token}; {@link com.dailymarket.platform.client.ServiceClients} does that.
 */
public class InternalTokenFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Internal-Token";

    private final byte[] token;
    private final ObjectMapper mapper;

    public InternalTokenFilter(String token, ObjectMapper mapper) {
        this.token = token == null || token.isBlank() ? null : token.getBytes(StandardCharsets.UTF_8);
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return token == null || !request.getRequestURI().startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String sent = req.getHeader(HEADER);
        if (sent == null || !MessageDigest.isEqual(token, sent.getBytes(StandardCharsets.UTF_8))) {
            PlatformSecurityConfiguration.writeProblem(res, mapper,
                    ProblemDetails.of(ErrorCode.FORBIDDEN, "INTERNAL_ONLY", "Internal endpoint", null));
            return;
        }
        chain.doFilter(req, res);
    }
}
