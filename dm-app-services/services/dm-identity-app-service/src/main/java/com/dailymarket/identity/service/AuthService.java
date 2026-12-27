package com.dailymarket.identity.service;

import com.dailymarket.identity.client.CustomerClient;
import com.dailymarket.identity.client.CustomerClient.CustomerProfile;
import com.dailymarket.identity.client.GithubClient;
import com.dailymarket.identity.client.GoogleClient;
import com.dailymarket.identity.client.SocialProfile;
import com.dailymarket.identity.config.IdentityProperties;
import com.dailymarket.identity.domain.PasswordResetToken;
import com.dailymarket.identity.domain.RefreshToken;
import com.dailymarket.identity.domain.StaffMember;
import com.dailymarket.identity.domain.User;
import com.dailymarket.identity.domain.UserSocialLogin;
import com.dailymarket.identity.domain.UserStatus;
import com.dailymarket.identity.dto.AuthDtos.LoginRequest;
import com.dailymarket.identity.dto.AuthDtos.OtpSent;
import com.dailymarket.identity.dto.AuthDtos.OtpVerifyRequest;
import com.dailymarket.identity.dto.AuthDtos.Session;
import com.dailymarket.identity.dto.AuthDtos.SocialLoginRequest;
import com.dailymarket.identity.dto.AuthDtos.UserView;
import com.dailymarket.identity.exception.IdentityExceptions;
import com.dailymarket.identity.exception.IdentityExceptions.GoneException;
import com.dailymarket.identity.repository.PasswordResetTokenRepository;
import com.dailymarket.identity.repository.SocialLoginRepository;
import com.dailymarket.identity.repository.StaffRepository;
import com.dailymarket.identity.repository.UserRepository;
import com.dailymarket.identity.service.TokenService.Issued;
import com.dailymarket.identity.service.TokenService.Kind;
import com.dailymarket.identity.service.TokenService.Principal;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.IdentityEvents.UserRegisteredEvent;
import com.dailymarket.platform.events.NotificationRequestedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** auth.*: password, OTP and social sign-in, refresh-token rotation, logout and password reset. */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final StaffRepository staff;
    private final SocialLoginRepository socials;
    private final PasswordResetTokenRepository resets;
    private final TokenService tokens;
    private final PasswordEncoder passwords;
    private final AttemptLimiter limiter;
    private final OtpStore otps;
    private final OutboxPublisher outbox;
    private final CustomerClient customers;
    private final GoogleClient google;
    private final GithubClient github;
    private final IdentityProperties props;
    private final String dummyHash;

    public AuthService(UserRepository users, StaffRepository staff, SocialLoginRepository socials,
                       PasswordResetTokenRepository resets, TokenService tokens, PasswordEncoder passwords,
                       AttemptLimiter limiter, OtpStore otps, OutboxPublisher outbox, CustomerClient customers,
                       GoogleClient google, GithubClient github, IdentityProperties props) {
        this.users = users;
        this.staff = staff;
        this.socials = socials;
        this.resets = resets;
        this.tokens = tokens;
        this.passwords = passwords;
        this.limiter = limiter;
        this.otps = otps;
        this.outbox = outbox;
        this.customers = customers;
        this.google = google;
        this.github = github;
        this.props = props;
        this.dummyHash = passwords.encode("timing-equaliser-" + UUID.randomUUID());
    }

    // ------------------------------------------------------------------ password login

    /**
     * auth.login ("Log in or sign up", like the web app). Customers first (unless {@code admin: true}), then staff.
     * An e-mail that belongs to nobody creates a customer account with that password (8+ characters) and answers
     * {@code isNewUser: true}. Failures are counted per e-mail: after {@code dm.identity.login.max-failures} the e-mail
     * is locked out for {@code lockout} (429).
     */
    @Transactional(noRollbackFor = ApiException.class)
    public Session login(LoginRequest r, String userAgent) {
        return login(r, userAgent, null);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Session login(LoginRequest r, String userAgent, String language) {
        String email = r.email().trim();
        String key = "login:" + email.toLowerCase();
        limiter.lockedFor(key).ifPresent(d -> {
            throw IdentityExceptions.rateLimited("Too many attempts. Try again in " + minutes(d) + " minute(s).");
        });
        boolean adminOnly = Boolean.TRUE.equals(r.admin());
        Optional<User> user = adminOnly ? Optional.empty() : users.findByEmail(email);
        if (user.isPresent() && passwordMatches(r.password(), user.get().getPasswordHash())) {
            User u = user.get();
            if (u.getStatus() == UserStatus.BLOCKED) throw IdentityExceptions.blocked();
            if (u.getStatus() == UserStatus.ACTIVE) {
                limiter.reset(key);
                u.setLastLoginAt(now());
                return customerSession(u, userAgent, null).withNewUser(false);
            }
        }
        Optional<StaffMember> member = staff.findByEmail(email);
        if (member.isPresent() && member.get().isActive() && passwordMatches(r.password(), member.get().getPasswordHash())) {
            limiter.reset(key);
            member.get().setLastLoginAt(now());
            return staffSession(member.get(), userAgent, null).withNewUser(false);
        }
        if (!adminOnly && member.isEmpty() && user.isEmpty()) {
            return signUpWithPassword(email, r.password(), userAgent, language);
        }
        limiter.hit(key, props.getLogin().getMaxFailures(), props.getLogin().getWindow(), props.getLogin().getLockout());
        throw IdentityExceptions.invalidCredentials();
    }

    /** First login with a new e-mail: the customer account is created with this password. */
    private Session signUpWithPassword(String email, String password, String userAgent, String language) {
        if (password.length() < 8) throw ApiException.validation("password", "Password must be at least 8 characters");
        User u = User.withEmail(email);
        u.setPasswordHash(passwords.encode(password));
        u = users.save(u);
        u.setLastLoginAt(now());
        publishRegistered(u, "email", null, null, language);
        return customerSession(u, userAgent, null).withNewUser(true);
    }

    /** Constant-ish time: an unknown account or a non-BCrypt hash still costs one BCrypt check. */
    boolean passwordMatches(String raw, String hash) {
        if (hash == null || !hash.startsWith("$2")) {
            passwords.matches(raw, dummyHash);
            return false;
        }
        return passwords.matches(raw, hash);
    }

    // ------------------------------------------------------------------ refresh / logout

    /** Rotates a refresh token: the old one is revoked, a new pair in the same family is returned. */
    @Transactional(noRollbackFor = ApiException.class)
    public Session refresh(String refreshToken, String userAgent) {
        RefreshToken old = tokens.consume(refreshToken);
        if (old.isStaff()) {
            StaffMember s = staff.findById(old.getStaffMemberId()).filter(StaffMember::isActive)
                    .orElseThrow(IdentityExceptions::invalidRefreshToken);
            return staffSession(s, userAgent, old.getFamilyId());
        }
        User u = users.findById(old.getUserId()).orElseThrow(IdentityExceptions::invalidRefreshToken);
        if (u.getStatus() == UserStatus.BLOCKED) throw IdentityExceptions.blocked();
        if (!u.isActive()) throw IdentityExceptions.invalidRefreshToken();
        return customerSession(u, userAgent, old.getFamilyId());
    }

    /** auth.logout: this device's session when its refresh token is sent, otherwise every session of the caller. */
    @Transactional
    public void logout(CurrentUser user, String refreshToken) {
        boolean hasRefresh = refreshToken != null && !refreshToken.isBlank();
        if (user == null || !user.isAuthenticated()) {
            // public call (the access token already expired): holding the refresh token is the proof
            if (hasRefresh) tokens.revokeFamily(refreshToken);
            return;
        }
        Kind kind = user.isAdmin() ? Kind.STAFF : Kind.CUSTOMER;
        if (hasRefresh) {
            tokens.revokeFamilyOf(refreshToken, kind, user.requireUserId());
        } else {
            tokens.revokeAll(kind, user.requireUserId());
        }
    }

    // ------------------------------------------------------------------ OTP

    /** auth.otpRequest. In dev the code is {@code dm.identity.dev-otp-code}; otherwise an SMS is requested via the outbox. */
    @Transactional
    public OtpSent requestOtp(String rawPhone) {
        String phone = Phones.normalise(rawPhone);
        IdentityProperties.Otp cfg = props.getOtp();
        Instant now = Instant.now();
        otps.get(phone).ifPresent(p -> {
            Duration wait = Duration.between(now, p.sentAt().plus(cfg.getResendAfter()));
            if (!wait.isNegative() && !wait.isZero()) {
                throw IdentityExceptions.rateLimited("Please wait " + Math.max(1, wait.toSeconds()) + " seconds before asking for a new code.");
            }
        });
        String key = "otp-send:" + phone;
        limiter.lockedFor(key).ifPresent(d -> {
            throw IdentityExceptions.rateLimited("Too many codes. Try again in " + minutes(d) + " minute(s).");
        });
        limiter.hit(key, cfg.getMaxPerHour(), Duration.ofHours(1), Duration.ofHours(1));

        String devCode = props.getDevOtpCode();
        String code = devCode != null && !devCode.isBlank() ? devCode : Secrets.newNumericCode(cfg.getLength());
        otps.put(phone, otpHash(phone, code), now.plus(cfg.getTtl()));
        if (devCode == null || devCode.isBlank()) {
            // customerId null: dm-notification-app-service sends it directly by SMS and does not keep it in the bell
            Map<String, String> params = new LinkedHashMap<>();
            params.put("phone", phone);
            params.put("code", code);
            params.put("minutes", String.valueOf(cfg.getTtl().toMinutes()));
            params.put("body", "Your DailyMarket code is {{code}}. It expires in {{minutes}} minutes. Never share it.");
            outbox.publish("notification", UUID.randomUUID(), EventTypes.NOTIFICATION_REQUESTED,
                    new NotificationRequestedEvent(null, "auth.otp", params, List.of("sms"), null, now));
        } else {
            log.debug("Dev OTP for {} is the configured dev code", phone);
        }
        return new OtpSent(true, cfg.getResendAfter().toSeconds(), cfg.getTtl().toSeconds(), code.length());
    }

    /** auth.otpVerify: logs in, creating the account (and publishing user.registered) on first use of the number. */
    @Transactional
    public Session verifyOtp(OtpVerifyRequest r, String userAgent, String language) {
        String phone = Phones.normalise(r.phone());
        // 410 OTP_EXPIRED: never sent, expired or already used
        OtpStore.Pending pending = otps.get(phone).orElseThrow(IdentityExceptions::otpExpired);
        if (pending.attempts() >= props.getOtp().getMaxAttempts()) {
            otps.remove(phone);
            throw IdentityExceptions.rateLimited("Too many wrong codes. Ask for a new one.");
        }
        if (!Secrets.constantTimeEquals(otpHash(phone, r.code()), pending.codeHash())) {
            // after max-attempts wrong codes the next try is 429 (above) and the code is discarded
            otps.failedAttempt(phone);
            throw IdentityExceptions.otpInvalid();
        }
        otps.remove(phone);

        boolean isNew = false;
        User user = users.findByPhone(phone).orElse(null);
        if (user == null) {
            user = users.save(User.withPhone(phone));
            String name = r.name() == null || r.name().isBlank() ? null : r.name().trim();
            publishRegistered(user, "otp", name, r.referralCode(), language);
            isNew = true;
        }
        if (user.getStatus() == UserStatus.BLOCKED) throw IdentityExceptions.blocked();
        if (!user.isActive()) throw IdentityExceptions.otpInvalid();
        user.setLastLoginAt(now());
        return customerSession(user, userAgent, null).withNewUser(isNew);
    }

    static byte[] otpHash(String phone, String code) {
        return Secrets.sha256(phone + ":" + code);
    }

    // ------------------------------------------------------------------ social

    /**
     * auth.social. Google: verified ID token; GitHub: OAuth code exchange. The account is found by the provider link,
     * then by verified e-mail (and linked), else created. Links are stored in user_social_logins
     * (provider_subject = Google "sub" / GitHub user id).
     */
    @Transactional
    public Session social(String provider, SocialLoginRequest r, String userAgent, String language) {
        String p = provider == null ? "" : provider.toLowerCase();
        if (!p.equals("google") && !p.equals("github")) {
            throw new ApiException(com.dailymarket.platform.error.ErrorCode.NOT_FOUND, "NOT_FOUND",
                    "Sign-in with " + provider + " isn't available");
        }
        boolean hasCode = r.code() != null && !r.code().isBlank();
        boolean hasIdToken = r.idToken() != null && !r.idToken().isBlank();
        if (!hasCode && !(p.equals("google") && hasIdToken)) throw ApiException.validation("code", "Missing authorization code");
        // Google: the web app's authorization-code flow (code) or an ID token from the Google SDKs (idToken)
        SocialProfile profile = switch (p) {
            case "google" -> hasCode ? google.exchange(r.code(), r.redirectUri()) : google.verify(r.idToken());
            default -> github.exchange(r.code(), r.redirectUri());
        };
        boolean storable = UserSocialLogin.STORABLE_PROVIDERS.contains(profile.provider());
        User user = storable
                ? socials.findByProviderAndProviderSubject(profile.provider(), profile.subject())
                        .flatMap(s -> users.findById(s.getUserId())).orElse(null)
                : null;
        boolean isNew = false;
        if (user == null) {
            String email = profile.verifiedEmail();
            if (email == null) {
                throw ApiException.businessRule("SOCIAL_EMAIL_REQUIRED",
                        "Your " + profile.provider() + " account has no verified e-mail. Please use another way to sign in.");
            }
            user = users.findByEmail(email).orElse(null);
            if (user == null && staff.findByEmail(email).isPresent()) throw IdentityExceptions.staffMustUsePassword();
            if (user == null) {
                user = users.save(User.withEmail(email));
                publishRegistered(user, profile.provider(), profile.name(), r.referralCode(), language);
                isNew = true;
            }
            if (storable) socials.save(new UserSocialLogin(user.getId(), profile.provider(), profile.subject()));
        }
        if (user.getStatus() == UserStatus.BLOCKED) throw IdentityExceptions.blocked();
        if (!user.isActive()) throw IdentityExceptions.invalidSocialToken(profile.provider());
        user.setLastLoginAt(now());
        return customerSession(user, userAgent, null).withNewUser(isNew);
    }

    // ------------------------------------------------------------------ password reset

    /** auth.passwordReset: always "sent" (no account enumeration). Rate-limited per e-mail. */
    @Transactional
    public void requestPasswordReset(String email) {
        String key = "reset:" + email.trim().toLowerCase();
        if (limiter.lockedFor(key).isPresent()) return;
        limiter.hit(key, 3, Duration.ofMinutes(15), Duration.ofMinutes(15));
        users.findByEmail(email.trim()).filter(User::isActive).ifPresent(u -> {
            OffsetDateTime now = now();
            resets.invalidateAll(u.getId(), now);
            String raw = Secrets.newToken();
            PasswordResetToken t = resets.save(new PasswordResetToken(u.getId(), Secrets.sha256(raw), now.plus(props.getPasswordReset().getTtl())));
            String link = props.getPasswordReset().getLinkBase() + raw;
            if (props.isLogLinks()) log.info("[dev] Password reset link for user {}: {}", u.getId(), link);
            Map<String, String> params = new LinkedHashMap<>();
            params.put("email", u.getEmail());
            params.put("resetUrl", link);
            params.put("minutes", String.valueOf(props.getPasswordReset().getTtl().toMinutes()));
            params.put("title", "Reset your DailyMarket password");
            params.put("body", "Use this link within {{minutes}} minutes to set a new password: {{resetUrl}}");
            // customerId null: sent straight to the e-mail address, never stored as a bell notification
            outbox.publish("notification", "password-reset:" + t.getId(), EventTypes.NOTIFICATION_REQUESTED,
                    new NotificationRequestedEvent(null, "auth.password_reset", params, List.of("email"),
                            "password-reset:" + t.getId(), now.toInstant()));
        });
    }

    /**
     * auth.passwordSet: a customer reset link, or a staff invite link (accepting the invite sets the first password).
     * Unknown, used or expired links are 410 TOKEN_EXPIRED. All the customer's sessions are revoked.
     */
    @Transactional
    public void setPassword(String token, String newPassword) {
        byte[] hash = Secrets.sha256(token);
        OffsetDateTime now = now();
        Optional<PasswordResetToken> reset = resets.findByTokenHash(hash);
        if (reset.isPresent()) {
            PasswordResetToken t = reset.get();
            if (!t.isUsable(now)) throw expired();
            User u = users.findById(t.getUserId()).filter(User::isActive).orElseThrow(AuthService::expired);
            u.setPasswordHash(passwords.encode(newPassword));
            t.use(now);
            resets.invalidateAll(u.getId(), now);
            tokens.revokeAll(Kind.CUSTOMER, u.getId());
            return;
        }
        StaffMember s = staff.findByInviteTokenHash(hash).orElseThrow(AuthService::expired);
        if (!s.isActive() || s.getInvitedAt() == null || s.getInvitedAt().plus(props.getPasswordReset().getInviteTtl()).isBefore(now)) {
            throw expired();
        }
        s.setPasswordHash(passwords.encode(newPassword));
        s.setInviteTokenHash(null);
        tokens.revokeAll(Kind.STAFF, s.getId());
    }

    private static GoneException expired() {
        return new GoneException("TOKEN_EXPIRED", "This reset link has expired or was already used. Ask for a new one.");
    }

    // ------------------------------------------------------------------ sessions

    Session customerSession(User u, String userAgent, UUID familyId) {
        Optional<CustomerProfile> profile = customers.profile(u.getId());
        String name = profile.map(CustomerProfile::fullName).filter(n -> !n.isBlank())
                .orElse(u.getEmail() != null && u.getEmail().contains("@") ? u.getEmail().substring(0, u.getEmail().indexOf('@')) : null);
        String lang = profile.map(CustomerProfile::language).orElse("en");
        Issued t = tokens.issue(new Principal(Kind.CUSTOMER, u.getId(), u.getPublicId(), name, List.of(Roles.CUSTOMER), List.of()),
                familyId, userAgent);
        UserView view = UserView.builder().id(u.getPublicId().toString()).name(name).email(u.getEmail()).phone(u.getPhone())
                .lang(lang).createdAt(u.getCreatedAt()).build();
        return new Session(view, t.accessToken(), t.accessExpiresAt(), t.refreshToken(), t.refreshExpiresAt(), false, null);
    }

    Session staffSession(StaffMember s, String userAgent, UUID familyId) {
        // the six role permissions plus the finer keys they cover (products, inventory, reviews, content); Owner gets "*"
        List<String> perms = StaffPermissions.expand(staff.permissionCodes(s.getId()), s.getRole().isLocked());
        Issued t = tokens.issue(new Principal(Kind.STAFF, s.getId(), s.getPublicId(), s.getFullName(), List.of(Roles.ADMIN), perms),
                familyId, userAgent);
        UserView view = UserView.builder().id(s.getPublicId().toString()).name(s.getFullName()).email(s.getEmail())
                .lang("en").createdAt(s.getCreatedAt()).role(s.getRole().getLabel()).permissions(perms).build();
        return new Session(view, t.accessToken(), t.accessExpiresAt(), t.refreshToken(), t.refreshExpiresAt(), true, null);
    }

    private void publishRegistered(User u, String method, String fullName, String referralCode, String language) {
        outbox.publish("user", u.getId(), EventTypes.USER_REGISTERED, new UserRegisteredEvent(
                u.getId(), u.getPublicId(), u.getEmail(), u.getPhone(), fullName, normaliseLanguage(language),
                method, referralCode == null || referralCode.isBlank() ? null : referralCode.trim(), Instant.now()));
    }

    static String normaliseLanguage(String language) {
        if (language == null || language.isBlank()) return "en";
        String l = language.trim().toLowerCase();
        l = l.length() > 2 ? l.substring(0, 2) : l;
        return switch (l) {
            case "zh", "ms" -> l;
            default -> "en";
        };
    }

    private static long minutes(Duration d) {
        return Math.max(1, (d.toSeconds() + 59) / 60);
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
