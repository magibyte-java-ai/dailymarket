package com.dailymarket.identity.exception;

import com.dailymarket.identity.exception.IdentityExceptions.GoneException;
import com.dailymarket.identity.exception.IdentityExceptions.ProviderUnavailableException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.error.ProblemDetails;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Problems the platform handler can't express: 410 TOKEN_EXPIRED (no GONE in ErrorCode) and unreachable identity
 * providers. Ordered before the platform's catch-all handler.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class IdentityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(IdentityExceptionHandler.class);

    @ExceptionHandler(GoneException.class)
    public ResponseEntity<ProblemDetail> gone(GoneException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.GONE, ex.getMessage());
        ProblemDetails.decorate(pd, ErrorCode.BUSINESS_RULE, ex.reason(), ex.fields());
        pd.setType(URI.create(ProblemDetails.TYPE_BASE + "gone"));
        pd.setTitle("Gone");
        pd.setProperty("code", "GONE");
        return ResponseEntity.status(HttpStatus.GONE).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(pd);
    }

    @ExceptionHandler(ProviderUnavailableException.class)
    public ResponseEntity<ProblemDetail> providerDown(ProviderUnavailableException ex) {
        log.warn("{}", ex.getMessage());
        ProblemDetail pd = ProblemDetails.of(ErrorCode.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                "Social sign-in is temporarily unavailable. Please try again shortly.", null);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(pd);
    }
}
