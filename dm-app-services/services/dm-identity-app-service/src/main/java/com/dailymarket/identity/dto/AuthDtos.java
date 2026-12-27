package com.dailymarket.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.Builder;

/** Requests and responses of the auth.* endpoints (prototype/js/api-spec.js). */
public final class AuthDtos {
    private AuthDtos() {}

    /** auth.login. {@code admin: true} signs in to the admin console (staff account) only. */
    public record LoginRequest(
            @NotBlank(message = "Email is required") @Email(regexp = "^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$", message = "Enter a valid email address") @Size(max = 254) String email,
            @NotBlank(message = "Password is required") @Size(max = 128) String password,
            Boolean admin) {}

    /** auth.social: Google sends {@code idToken}; GitHub sends the OAuth {@code code} (+ the redirectUri used). */
    public record SocialLoginRequest(@Size(max = 4096) String idToken, @Size(max = 512) String code,
                                     @Size(max = 512) String redirectUri, @Size(max = 40) String referralCode) {}

    public record OtpRequest(@NotBlank(message = "Enter a valid Malaysian mobile number") @Size(max = 20) String phone) {}

    public record OtpVerifyRequest(
            @NotBlank(message = "Enter a valid Malaysian mobile number") @Size(max = 20) String phone,
            @NotBlank(message = "Verification code is required") @Pattern(regexp = "^[0-9]{4,8}$", message = "Verification code is required") String code,
            @Size(max = 40) String referralCode,
            /** the new account's name when the number signs up (optional) */
            @Size(max = 120) String name) {

        public OtpVerifyRequest(String phone, String code, String referralCode) {
            this(phone, code, referralCode, null);
        }
    }

    public record PasswordResetRequest(@NotBlank(message = "Email is required") @Email(regexp = "^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$", message = "Enter a valid email address") @Size(max = 254) String email) {}

    public record PasswordSetRequest(
            @NotBlank @Size(max = 200) String resetToken,
            @NotBlank(message = "Password must be at least 8 characters") @Size(min = 8, max = 128, message = "Password must be at least 8 characters") String password) {}

    public record RefreshRequest(@NotBlank @Size(max = 200) String refreshToken) {}

    public record LogoutRequest(@Size(max = 200) String refreshToken) {}

    /** The spec's User; {@code role} and {@code permissions} only for staff sessions. */
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record UserView(String id, String name, String email, String phone, String lang, OffsetDateTime createdAt,
                           String role, List<String> permissions) {

        /** {@code name} is always a string (the storefront's User type): "" for a new phone sign-up without one. */
        public UserView {
            if (name == null) name = "";
        }
    }

    /**
     * The web app's Session plus the rotating refresh token. {@code admin} is true for staff (admin console) sessions;
     * {@code isNewUser} is set by the login endpoints (true when the call created the account), not by refresh.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Session(UserView user, String token, OffsetDateTime expiresAt, String refreshToken,
                          OffsetDateTime refreshExpiresAt, boolean admin, Boolean isNewUser) {

        public Session withNewUser(boolean isNew) {
            return new Session(user, token, expiresAt, refreshToken, refreshExpiresAt, admin, isNew);
        }
    }

    public record OtpSent(boolean sent, long resendAfterSeconds, long expiresInSeconds, int codeLength) {}

    public record Sent(boolean sent) {}

    public record Updated(boolean updated) {}
}
