package com.dailymarket.identity.exception;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import java.util.Map;

/**
 * Identity's error vocabulary (the web app's auth contract: dm-app-web/src/mocks/handlers/auth.ts). Everything is an
 * {@link ApiException} except {@link GoneException}: the platform's {@link ErrorCode} has no 410, see
 * {@link IdentityExceptionHandler}.
 */
public final class IdentityExceptions {
    private IdentityExceptions() {}

    /** 401 INVALID_CREDENTIALS; the login form shows it under the password field. */
    public static ApiException invalidCredentials() {
        return new ApiException(ErrorCode.UNAUTHENTICATED, "INVALID_CREDENTIALS", "Enter a valid password",
                Map.of("password", "Enter a valid password"));
    }

    public static ApiException blocked() {
        return new ApiException(ErrorCode.FORBIDDEN, "ACCOUNT_BLOCKED", "This account is blocked. Please contact DailyMarket.");
    }

    public static ApiException rateLimited(String message) {
        return new ApiException(ErrorCode.RATE_LIMITED, "RATE_LIMITED", message);
    }

    /** 400 OTP_INVALID (wrong code), shown under the code field. */
    public static ApiException otpInvalid() {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "OTP_INVALID", "Your verification code is incorrect",
                Map.of("code", "Your verification code is incorrect"));
    }

    /** 410 OTP_EXPIRED: no pending code for the number (never sent, expired or already used). */
    public static GoneException otpExpired() {
        String msg = "This code has expired. Ask for a new one.";
        return new GoneException("OTP_EXPIRED", msg, Map.of("code", msg));
    }

    public static ApiException invalidRefreshToken() {
        return new ApiException(ErrorCode.UNAUTHENTICATED, "REFRESH_INVALID", "Please log in again");
    }

    /** 401 SOCIAL_FAILED: the provider refused the code / token. */
    public static ApiException invalidSocialToken(String provider) {
        String label = "github".equalsIgnoreCase(provider) ? "GitHub" : "google".equalsIgnoreCase(provider) ? "Google" : provider;
        return new ApiException(ErrorCode.UNAUTHENTICATED, "SOCIAL_FAILED", "We couldn't sign you in with " + label + ". Please try again.");
    }

    public static ApiException providerNotConfigured(String provider) {
        return new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "PROVIDER_NOT_CONFIGURED", provider + " sign-in is not available right now.");
    }

    public static ApiException staffMustUsePassword() {
        return new ApiException(ErrorCode.FORBIDDEN, "FORBIDDEN", "Staff accounts log in with e-mail and password");
    }

    /** 410 Gone (TOKEN_EXPIRED, OTP_EXPIRED). */
    public static class GoneException extends RuntimeException {
        private final String reason;
        private final Map<String, String> fields;

        public GoneException(String reason, String message) {
            this(reason, message, null);
        }

        public GoneException(String reason, String message, Map<String, String> fields) {
            super(message);
            this.reason = reason;
            this.fields = fields;
        }

        public String reason() {
            return reason;
        }

        public Map<String, String> fields() {
            return fields;
        }
    }

    /** An identity provider (Google JWKS) could not be reached; counted by the circuit breaker, answered with 503. */
    public static class ProviderUnavailableException extends RuntimeException {
        public ProviderUnavailableException(String provider, Throwable cause) {
            super(provider + " is unreachable: " + cause.getMessage(), cause);
        }
    }
}
