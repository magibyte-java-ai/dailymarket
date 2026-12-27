package com.dailymarket.identity.service;

import com.dailymarket.identity.domain.User;
import com.dailymarket.identity.domain.UserStatus;
import com.dailymarket.identity.repository.PasswordResetTokenRepository;
import com.dailymarket.identity.repository.SocialLoginRepository;
import com.dailymarket.identity.dto.AdminDtos.CredentialsRequest;
import com.dailymarket.identity.dto.AdminDtos.InternalUserView;
import com.dailymarket.identity.repository.StaffRepository;
import com.dailymarket.identity.repository.UserRepository;
import com.dailymarket.platform.error.ErrorCode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.dailymarket.identity.service.TokenService.Kind;
import com.dailymarket.platform.error.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Account state changes driven by other services: block/unblock (dm-customer-app-service) and PDPA erasure. */
@Service
public class UserAccountService {

    private static final Logger log = LoggerFactory.getLogger(UserAccountService.class);

    private final UserRepository users;
    private final SocialLoginRepository socials;
    private final PasswordResetTokenRepository resets;
    private final TokenService tokens;
    private final StaffRepository staff;
    private final PasswordEncoder passwords;

    public UserAccountService(UserRepository users, SocialLoginRepository socials, PasswordResetTokenRepository resets,
                              TokenService tokens, StaffRepository staff, PasswordEncoder passwords) {
        this.users = users;
        this.socials = socials;
        this.resets = resets;
        this.tokens = tokens;
        this.staff = staff;
        this.passwords = passwords;
    }

    /** PATCH /internal/users/{userId}/status. Blocking revokes every refresh token (access tokens expire within 15 min). */
    @Transactional
    public void setStatus(Long userId, String status) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("user", userId));
        if (u.getStatus() == UserStatus.DELETED) throw ApiException.businessRule("USER_DELETED", "This account was deleted");
        UserStatus target = "blocked".equals(status) ? UserStatus.BLOCKED : UserStatus.ACTIVE;
        u.setStatus(target);
        if (target == UserStatus.BLOCKED) tokens.revokeAll(Kind.CUSTOMER, userId);
    }

    /** CUSTOMER_DELETED: anonymise the login, unlink providers, drop reset links and revoke all tokens. */
    @Transactional
    public void anonymise(Long userId) {
        users.findById(userId).ifPresentOrElse(u -> {
            u.anonymise();
            socials.deleteAllForUser(userId);
            resets.deleteAllForUser(userId);
            int revoked = tokens.revokeAll(Kind.CUSTOMER, userId);
            log.info("User {} anonymised ({} refresh token(s) revoked)", userId, revoked);
        }, () -> log.info("CUSTOMER_DELETED for unknown user {}: nothing to do", userId));
    }

    // ------------------------------------------------------------------ internal: dm-customer-app-service's account page

    /** POST /internal/users/lookup: unknown ids are left out. */
    @Transactional(readOnly = true)
    public List<InternalUserView> lookup(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        return users.findAllById(new LinkedHashSet<>(ids)).stream().map(UserAccountService::view).toList();
    }

    /** GET /internal/users/by-email: case-insensitive; 404 when nobody has it. */
    @Transactional(readOnly = true)
    public InternalUserView byEmail(String email) {
        if (email == null || email.isBlank()) throw ApiException.validation("email", "Email is required");
        return users.findByEmail(email.trim()).map(UserAccountService::view)
                .orElseThrow(() -> ApiException.notFound("user", email.trim()));
    }

    /**
     * PATCH /internal/users/{id}/credentials. A new password needs the current one when the account has a password
     * (403 WRONG_PASSWORD); an e-mail or phone already used by someone else is 409 EMAIL_TAKEN / PHONE_TAKEN.
     */
    @Transactional
    public InternalUserView updateCredentials(Long userId, CredentialsRequest r) {
        User u = users.findById(userId).filter(x -> x.getStatus() != UserStatus.DELETED)
                .orElseThrow(() -> ApiException.notFound("user", userId));
        if (r.email() != null && !r.email().isBlank() && !r.email().trim().equalsIgnoreCase(u.getEmail())) {
            String email = r.email().trim();
            boolean taken = users.findByEmail(email).filter(o -> !o.getId().equals(userId)).isPresent()
                    || staff.findByEmail(email).isPresent();
            if (taken) throw new ApiException(ErrorCode.CONFLICT, "EMAIL_TAKEN", "That e-mail is already registered.",
                    Map.of("email", "That e-mail is already registered."));
            u.setEmail(email);
        }
        if (r.phone() != null && !r.phone().isBlank()) {
            String phone = Phones.normalise(r.phone());
            if (!phone.equals(u.getPhone())) {
                if (users.findByPhone(phone).filter(o -> !o.getId().equals(userId)).isPresent()) {
                    throw new ApiException(ErrorCode.CONFLICT, "PHONE_TAKEN", "That mobile number is already registered.",
                            Map.of("phone", "That mobile number is already registered."));
                }
                u.setPhone(phone);
            }
        }
        if (r.password() != null && !r.password().isBlank()) {
            if (u.getPasswordHash() != null && (r.currentPassword() == null || !matches(r.currentPassword(), u.getPasswordHash()))) {
                throw wrongPassword("currentPassword", "Your current password is incorrect");
            }
            u.setPasswordHash(passwords.encode(r.password()));
            resets.invalidateAll(u.getId(), java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC));
        }
        return view(u);
    }

    /** POST /internal/users/{id}/password/verify (re-authentication before sensitive actions). No password set: OK. */
    @Transactional(readOnly = true)
    public void verifyPassword(Long userId, String password) {
        User u = users.findById(userId).filter(x -> x.getStatus() != UserStatus.DELETED)
                .orElseThrow(() -> ApiException.notFound("user", userId));
        if (u.getPasswordHash() == null) return;
        if (password == null || !matches(password, u.getPasswordHash())) {
            throw wrongPassword("password", "Your password is incorrect");
        }
    }

    private boolean matches(String raw, String hash) {
        return hash.startsWith("$2") && passwords.matches(raw, hash);
    }

    static ApiException wrongPassword(String field, String message) {
        return new ApiException(ErrorCode.FORBIDDEN, "WRONG_PASSWORD", message, Map.of(field, message));
    }

    static InternalUserView view(User u) {
        return new InternalUserView(u.getId(), u.getEmail(), u.getPhone(), u.getPasswordHash() != null, u.getLastLoginAt());
    }
}