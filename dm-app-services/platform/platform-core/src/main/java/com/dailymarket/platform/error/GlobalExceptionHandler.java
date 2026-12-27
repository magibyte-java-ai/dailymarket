package com.dailymarket.platform.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * One place that turns every exception into an RFC 7807 {@link ProblemDetail}
 * ({@code Content-Type: application/problem+json}).
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final DatabaseErrors databaseErrors;
    private final ObjectMapper objectMapper;

    public GlobalExceptionHandler(DatabaseErrors databaseErrors, ObjectMapper objectMapper) {
        this.databaseErrors = databaseErrors;
        this.objectMapper = objectMapper;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApi(ApiException ex) {
        if (ex.code().status().is5xxServerError()) {
            log.warn("{}: {}", ex.reason(), ex.getMessage());
        }
        return respond(ProblemDetails.of(ex));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(v -> {
            String path = v.getPropertyPath().toString();
            fields.putIfAbsent(path.substring(path.lastIndexOf('.') + 1), v.getMessage());
        });
        return respond(ProblemDetails.of(ErrorCode.VALIDATION_FAILED, "VALIDATION_FAILED", "Some fields need fixing", fields));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth instanceof AnonymousAuthenticationToken) {
            return respond(ProblemDetails.of(ErrorCode.UNAUTHENTICATED, "UNAUTHENTICATED", "Please log in to continue", null));
        }
        return respond(ProblemDetails.of(ErrorCode.FORBIDDEN, "FORBIDDEN", "You don't have permission to do this", null));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex) {
        return respond(ProblemDetails.of(ErrorCode.UNAUTHENTICATED, "UNAUTHENTICATED", "Please log in to continue", null));
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(OptimisticLockingFailureException ex) {
        return respond(ProblemDetails.of(ErrorCode.CONFLICT, "STALE_UPDATE",
                "Someone else changed this while you were editing. Reload and try again.", null));
    }

    @ExceptionHandler(CallNotPermittedException.class)
    public ResponseEntity<ProblemDetail> handleCircuitOpen(CallNotPermittedException ex) {
        log.warn("Circuit breaker open: {}", ex.getMessage());
        return respond(ProblemDetails.of(ErrorCode.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                "Part of the system is temporarily unavailable. Please try again shortly.", null));
    }

    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<ProblemDetail> handleUnreachable(ResourceAccessException ex) {
        log.warn("Downstream unreachable: {}", ex.getMessage());
        return respond(ProblemDetails.of(ErrorCode.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                "Part of the system is temporarily unavailable. Please try again shortly.", null));
    }

    /** A downstream service answered 4xx/5xx: pass its problem through (4xx) or report 502/503. */
    @ExceptionHandler(RestClientResponseException.class)
    public ResponseEntity<ProblemDetail> handleDownstream(RestClientResponseException ex) {
        HttpStatusCode status = ex.getStatusCode();
        if (status.is4xxClientError()) {
            try {
                ProblemDetail downstream = objectMapper.readValue(ex.getResponseBodyAsByteArray(), ProblemDetail.class);
                return ResponseEntity.status(status).contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON).body(downstream);
            } catch (Exception ignored) {
                return respond(ProblemDetails.of(ProblemDetails.codeFor(status), null, ex.getStatusText(), null));
            }
        }
        log.error("Downstream error {}: {}", status, ex.getResponseBodyAsString());
        return respond(ProblemDetails.of(ErrorCode.SERVICE_UNAVAILABLE, "DEPENDENCY_FAILED",
                "Part of the system failed to answer. Please try again shortly.", null));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        var translated = databaseErrors.translate(ex);
        if (translated.isPresent()) {
            return handleApi(translated.get());
        }
        log.error("Unhandled error", ex);
        return respond(ProblemDetails.of(ErrorCode.SERVER_ERROR, "SERVER_ERROR", "Something went wrong on our side.", null));
    }

    // ---- Spring MVC's own exceptions (400/404/405/415…) get the DM members too ----

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        ex.getBindingResult().getGlobalErrors().forEach(ge -> fields.putIfAbsent(ge.getObjectName(), ge.getDefaultMessage()));
        ProblemDetail pd = ProblemDetails.of(ErrorCode.VALIDATION_FAILED, "VALIDATION_FAILED", "Some fields need fixing", fields);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON).body(pd);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(r -> r.getResolvableErrors().forEach(e ->
                fields.putIfAbsent(r.getMethodParameter().getParameterName(), e.getDefaultMessage())));
        ProblemDetail pd = ProblemDetails.of(ErrorCode.VALIDATION_FAILED, "VALIDATION_FAILED", "Some fields need fixing", fields);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON).body(pd);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (body == null && ex instanceof org.springframework.web.ErrorResponse er) {
            body = er.getBody();   // e.g. missing request parameter: Spring passes no body here
        }
        if (body instanceof ProblemDetail pd && (pd.getProperties() == null || !pd.getProperties().containsKey("code"))) {
            ProblemDetails.decorate(pd, ProblemDetails.codeFor(statusCode), null, null);
        }
        return super.handleExceptionInternal(ex, body, headers, statusCode, request);
    }

    private static ResponseEntity<ProblemDetail> respond(ProblemDetail pd) {
        return ResponseEntity.status(pd.getStatus())
                .contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON)
                .body(pd);
    }
}
