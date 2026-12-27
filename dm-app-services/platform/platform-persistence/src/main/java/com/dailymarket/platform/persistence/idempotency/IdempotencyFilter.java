package com.dailymarket.platform.persistence.idempotency;

import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.error.ProblemDetails;
import com.dailymarket.platform.security.CurrentUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * {@code Idempotency-Key} support for unsafe requests (place order, start payment, refunds, wallet changes…).
 * A client that retries after a timeout sends the same key; the first request's response is replayed instead of
 * doing the work twice.
 *
 * <ul>
 *   <li>Same key + same request (method, path, body) after completion → stored response, header
 *       {@code Idempotent-Replayed: true}.</li>
 *   <li>Same key while the first request is still running → 409 REQUEST_IN_PROGRESS.</li>
 *   <li>Same key with a different request → 422 IDEMPOTENCY_KEY_REUSED.</li>
 *   <li>5xx or an exception releases the key so the client can retry.</li>
 * </ul>
 * Keys are scoped per caller (user id, guest cart id, or IP) and expire after 24 hours ({@code idempotency_keys}).
 */
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    private static final Set<String> UNSAFE = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public IdempotencyFilter(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !UNSAFE.contains(request.getMethod()) || request.getHeader(HEADER) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = request.getHeader(HEADER).trim();
        if (key.isEmpty() || key.length() > 100) {
            problem(response, ErrorCode.VALIDATION_FAILED, "VALIDATION_FAILED", "Idempotency-Key must be 1-100 characters");
            return;
        }
        CachedBodyRequest cached = new CachedBodyRequest(request);
        String principal = principal(request);
        byte[] hash = hash(request, cached.body);

        if (!claim(principal, key, hash)) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT request_hash, status, response_code, response_body::text AS body
                      FROM idempotency_keys WHERE principal_id = ? AND idempotency_key = ?
                    """, principal, key);
            if (rows.isEmpty()) {                       // released between our insert and select: try once more
                if (!claim(principal, key, hash)) {
                    problem(response, ErrorCode.CONFLICT, "REQUEST_IN_PROGRESS", "This request is already being processed");
                    return;
                }
            } else {
                Map<String, Object> row = rows.getFirst();
                if (!MessageDigest.isEqual((byte[]) row.get("request_hash"), hash)) {
                    problem(response, ErrorCode.BUSINESS_RULE, "IDEMPOTENCY_KEY_REUSED",
                            "This Idempotency-Key was already used for a different request");
                } else if ("in_progress".equals(row.get("status"))) {
                    problem(response, ErrorCode.CONFLICT, "REQUEST_IN_PROGRESS", "This request is already being processed");
                } else {
                    response.setStatus(((Number) row.get("response_code")).intValue());
                    response.setHeader("Idempotent-Replayed", "true");
                    Object body = row.get("body");
                    if (body != null) {
                        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                        response.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
                    }
                }
                return;
            }
        }

        ContentCachingResponseWrapper wrapped = new ContentCachingResponseWrapper(response);
        boolean completed = false;
        try {
            chain.doFilter(cached, wrapped);
            int status = wrapped.getStatus();
            if (status < 500) {
                String contentType = wrapped.getContentType();
                byte[] body = wrapped.getContentAsByteArray();
                String json = contentType != null && contentType.contains("json") && body.length > 0
                        ? new String(body, StandardCharsets.UTF_8) : null;
                jdbc.update("""
                        UPDATE idempotency_keys SET status = 'completed', response_code = ?, response_body = ?::jsonb
                         WHERE principal_id = ? AND idempotency_key = ?
                        """, status, json, principal, key);
                completed = true;
            }
        } finally {
            if (!completed) {
                jdbc.update("DELETE FROM idempotency_keys WHERE principal_id = ? AND idempotency_key = ?", principal, key);
            }
            wrapped.copyBodyToResponse();
        }
    }

    /** Inserts the key as in_progress. Expired keys are removed first. */
    private boolean claim(String principal, String key, byte[] hash) {
        jdbc.update("DELETE FROM idempotency_keys WHERE principal_id = ? AND idempotency_key = ? AND expires_at < now()", principal, key);
        return jdbc.update("""
                INSERT INTO idempotency_keys (principal_id, idempotency_key, request_hash, status)
                VALUES (?, ?, ?, 'in_progress') ON CONFLICT DO NOTHING
                """, principal, key, hash) == 1;
    }

    private static String principal(HttpServletRequest request) {
        CurrentUser user = CurrentUser.current();
        if (user.isAuthenticated()) return "user:" + user.userId();
        String cart = request.getHeader("X-Cart-Id");
        if (cart != null && !cart.isBlank()) return "cart:" + cart;
        return "ip:" + request.getRemoteAddr();
    }

    private static byte[] hash(HttpServletRequest request, byte[] body) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update((request.getMethod() + " " + request.getRequestURI() + "?" + request.getQueryString() + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            sha.update(body);
            return sha.digest();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void problem(HttpServletResponse response, ErrorCode code, String reason, String detail) throws IOException {
        ProblemDetail pd = ProblemDetails.of(code, reason, detail, null);
        response.setStatus(pd.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), pd);
    }

    /** Reads the body once so it can be hashed and still be read by the controller. */
    static final class CachedBodyRequest extends HttpServletRequestWrapper {
        final byte[] body;

        CachedBodyRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.body = request.getInputStream().readAllBytes();
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream in = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return in.read();
                }

                @Override
                public int read(byte[] b, int off, int len) {
                    return in.read(b, off, len);
                }

                @Override
                public boolean isFinished() {
                    return in.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
