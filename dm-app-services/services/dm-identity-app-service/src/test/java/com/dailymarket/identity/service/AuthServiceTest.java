package com.dailymarket.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.identity.client.CustomerClient;
import com.dailymarket.identity.client.GithubClient;
import com.dailymarket.identity.client.GoogleClient;
import com.dailymarket.identity.client.SocialProfile;
import com.dailymarket.identity.config.IdentityProperties;
import com.dailymarket.identity.domain.User;
import com.dailymarket.identity.dto.AuthDtos.LoginRequest;
import com.dailymarket.identity.dto.AuthDtos.OtpVerifyRequest;
import com.dailymarket.identity.dto.AuthDtos.SocialLoginRequest;
import com.dailymarket.identity.repository.PasswordResetTokenRepository;
import com.dailymarket.identity.repository.SocialLoginRepository;
import com.dailymarket.identity.repository.StaffRepository;
import com.dailymarket.identity.repository.UserRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.IdentityEvents.UserRegisteredEvent;
import com.dailymarket.platform.events.NotificationRequestedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AuthServiceTest {

    UserRepository users = mock(UserRepository.class);
    StaffRepository staff = mock(StaffRepository.class);
    SocialLoginRepository socials = mock(SocialLoginRepository.class);
    PasswordResetTokenRepository resets = mock(PasswordResetTokenRepository.class);
    TokenService tokens = mock(TokenService.class);
    BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    OutboxPublisher outbox = mock(OutboxPublisher.class);
    CustomerClient customers = mock(CustomerClient.class);
    GoogleClient google = mock(GoogleClient.class);
    GithubClient github = mock(GithubClient.class);
    IdentityProperties props = new IdentityProperties();
    OtpStore otps = new InMemoryOtpStore();
    AuthService auth;

    @BeforeEach
    void setUp() {
        props.getLogin().setMaxFailures(3);
        auth = new AuthService(users, staff, socials, resets, tokens, passwords, new InMemoryAttemptLimiter(), otps, outbox,
                customers, google, github, props);
        when(customers.profile(any())).thenReturn(Optional.empty());
        when(tokens.issue(any(), any(), any())).thenReturn(new TokenService.Issued("jwt", OffsetDateTime.now(), "rt", OffsetDateTime.now()));
        when(users.save(any())).thenAnswer(i -> {
            User u = i.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(u, "id", 42L);
            return u;
        });
    }

    @Test
    void loginWithCorrectPassword() {
        User u = User.withEmail("john@example.com");
        u.setPasswordHash(passwords.encode("correct-horse"));
        when(users.findByEmail("john@example.com")).thenReturn(Optional.of(u));

        var session = auth.login(new LoginRequest("john@example.com", "correct-horse", null), "ua");

        assertThat(session.token()).isEqualTo("jwt");
        assertThat(session.user().name()).isEqualTo("john");
        assertThat(u.getLastLoginAt()).isNotNull();
    }

    @Test
    void repeatedFailuresLockTheEmailOut() {
        User u = User.withEmail("x@example.com");
        u.setPasswordHash(passwords.encode("the-real-one"));
        when(users.findByEmail(any())).thenReturn(Optional.of(u));
        when(staff.findByEmail(any())).thenReturn(Optional.empty());
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> auth.login(new LoginRequest("x@example.com", "bad", null), null))
                    .extracting(e -> ((ApiException) e).reason()).isEqualTo("INVALID_CREDENTIALS");
        }
        assertThatThrownBy(() -> auth.login(new LoginRequest("X@example.com", "bad", null), null))
                .extracting(e -> ((ApiException) e).reason()).isEqualTo("RATE_LIMITED");
    }

    @Test
    void nonBcryptHashNeverMatches() {
        assertThat(auth.passwordMatches("anything", "$argon2id$v=19$SAMPLE")).isFalse();
        assertThat(auth.passwordMatches("anything", null)).isFalse();
    }

    @Test
    void otpRequestPublishesSmsWithoutCustomer() {
        var sent = auth.requestOtp("012-345 6789");
        assertThat(sent.sent()).isTrue();
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("notification"), any(), eq(EventTypes.NOTIFICATION_REQUESTED), event.capture());
        NotificationRequestedEvent e = (NotificationRequestedEvent) event.getValue();
        assertThat(e.customerId()).isNull();
        assertThat(e.params()).containsEntry("phone", "+60123456789");
        // resend is throttled
        assertThatThrownBy(() -> auth.requestOtp("+60123456789"))
                .extracting(x -> ((ApiException) x).reason()).isEqualTo("RATE_LIMITED");
    }

    @Test
    void devOtpSignsUpANewUser() {
        props.setDevOtpCode("1234");
        when(users.findByPhone("+60123456789")).thenReturn(Optional.empty());
        auth.requestOtp("+60123456789");
        verify(outbox, never()).publish(any(), any(), eq(EventTypes.NOTIFICATION_REQUESTED), any());

        assertThatThrownBy(() -> auth.verifyOtp(new OtpVerifyRequest("+60123456789", "9999", null), null, "ms"))
                .extracting(x -> ((ApiException) x).reason()).isEqualTo("OTP_INVALID");
        var session = auth.verifyOtp(new OtpVerifyRequest("+60123456789", "1234", "JOHN10"), null, "ms-MY");

        assertThat(session.isNewUser()).isTrue();
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("user"), eq(42L), eq(EventTypes.USER_REGISTERED), event.capture());
        UserRegisteredEvent e = (UserRegisteredEvent) event.getValue();
        assertThat(e.signupMethod()).isEqualTo("otp");
        assertThat(e.language()).isEqualTo("ms");
        assertThat(e.referralCode()).isEqualTo("JOHN10");
        // a code works once: afterwards there is no pending code (410 OTP_EXPIRED)
        assertThatThrownBy(() -> auth.verifyOtp(new OtpVerifyRequest("+60123456789", "1234", null), null, null))
                .isInstanceOf(com.dailymarket.identity.exception.IdentityExceptions.GoneException.class)
                .extracting(x -> ((com.dailymarket.identity.exception.IdentityExceptions.GoneException) x).reason()).isEqualTo("OTP_EXPIRED");
    }

    @Test
    void githubSignInLinksExistingAccountByVerifiedEmailAndStoresTheLink() {
        when(github.exchange("code", null)).thenReturn(new SocialProfile("github", "77", "nur@example.com", true, "Nur"));
        when(socials.findByProviderAndProviderSubject("github", "77")).thenReturn(Optional.empty());
        User existing = User.withEmail("nur@example.com");
        org.springframework.test.util.ReflectionTestUtils.setField(existing, "id", 2L);
        when(users.findByEmail("nur@example.com")).thenReturn(Optional.of(existing));

        var session = auth.social("github", new SocialLoginRequest(null, "code", null, null), null, null);

        assertThat(session.isNewUser()).isFalse();
        ArgumentCaptor<com.dailymarket.identity.domain.UserSocialLogin> link = ArgumentCaptor.forClass(com.dailymarket.identity.domain.UserSocialLogin.class);
        verify(socials).save(link.capture());
        assertThat(link.getValue().getProvider()).isEqualTo("github");
        assertThat(link.getValue().getProviderSubject()).isEqualTo("77");
        assertThat(link.getValue().getUserId()).isEqualTo(2L);
        verify(outbox, never()).publish(any(), any(), eq(EventTypes.USER_REGISTERED), any());
    }

    @Test
    void linkedGithubAccountSignsInWithoutEmail() {
        when(github.exchange("code", null)).thenReturn(new SocialProfile("github", "77", null, false, "Nur"));
        when(socials.findByProviderAndProviderSubject("github", "77"))
                .thenReturn(Optional.of(new com.dailymarket.identity.domain.UserSocialLogin(2L, "github", "77")));
        User linked = User.withEmail("nur@example.com");
        when(users.findById(2L)).thenReturn(Optional.of(linked));

        var session = auth.social("github", new SocialLoginRequest(null, "code", null, null), null, null);

        assertThat(session.isNewUser()).isFalse();
        verify(socials, never()).save(any());
        verify(users, never()).findByEmail(any());
    }

    @Test
    void googleSignUpCreatesUserAndLink() {
        when(google.verify("tok")).thenReturn(new SocialProfile("google", "sub-1", "new@example.com", true, "New Person"));
        when(socials.findByProviderAndProviderSubject("google", "sub-1")).thenReturn(Optional.empty());
        when(users.findByEmail("new@example.com")).thenReturn(Optional.empty());

        var session = auth.social("google", new SocialLoginRequest("tok", null, null, null), null, "en");

        assertThat(session.isNewUser()).isTrue();
        verify(socials).save(any());
        verify(outbox).publish(eq("user"), eq(42L), eq(EventTypes.USER_REGISTERED), any());
    }

    @Test
    void unverifiedSocialEmailIsRefused() {
        when(google.verify("tok")).thenReturn(new SocialProfile("google", "sub-2", "x@example.com", false, null));
        when(socials.findByProviderAndProviderSubject(any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> auth.social("google", new SocialLoginRequest("tok", null, null, null), null, null))
                .extracting(x -> ((ApiException) x).reason()).isEqualTo("SOCIAL_EMAIL_REQUIRED");
    }

    @Test
    void phonesAreNormalised() {
        assertThat(Phones.normalise("0102486720")).isEqualTo("+60102486720");
        assertThat(Phones.normalise("60 12-345 6789")).isEqualTo("+60123456789");
        assertThatThrownBy(() -> Phones.normalise("+6512345678")).isInstanceOf(ApiException.class);
        assertThat(UUID.randomUUID()).isNotNull();
    }

    // ------------------------------------------------------------------ web-app contract (mocks/handlers/auth.ts)

    @Test
    void loginWithANewEmailSignsUp() {
        when(users.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(staff.findByEmail("new@example.com")).thenReturn(Optional.empty());

        var session = auth.login(new LoginRequest("new@example.com", "password123", null), "ua", "zh");

        assertThat(session.isNewUser()).isTrue();
        assertThat(session.admin()).isFalse();
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertThat(passwords.matches("password123", saved.getValue().getPasswordHash())).isTrue();
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("user"), eq(42L), eq(EventTypes.USER_REGISTERED), event.capture());
        assertThat(((UserRegisteredEvent) event.getValue()).signupMethod()).isEqualTo("email");
        assertThat(((UserRegisteredEvent) event.getValue()).language()).isEqualTo("zh");
    }

    @Test
    void signUpNeedsEightCharacters() {
        when(users.findByEmail(any())).thenReturn(Optional.empty());
        when(staff.findByEmail(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> auth.login(new LoginRequest("new@example.com", "short", null), null))
                .satisfies(x -> assertThat(((ApiException) x).fields()).containsKey("password"));
        verify(users, never()).save(any());
    }

    @Test
    void adminLoginNeverSignsUp() {
        when(staff.findByEmail(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> auth.login(new LoginRequest("new@example.com", "password123", true), null))
                .extracting(x -> ((ApiException) x).reason()).isEqualTo("INVALID_CREDENTIALS");
        verify(users, never()).save(any());
    }

    @Test
    void existingLoginIsNotNew() {
        User u = User.withEmail("john@example.com");
        u.setPasswordHash(passwords.encode("correct-horse"));
        when(users.findByEmail("john@example.com")).thenReturn(Optional.of(u));
        var session = auth.login(new LoginRequest("john@example.com", "correct-horse", null), "ua");
        assertThat(session.isNewUser()).isFalse();
    }

    @Test
    void otpCodeLengthAndTooManyWrongCodes() {
        props.setDevOtpCode("1234");
        var sent = auth.requestOtp("0102486720");
        assertThat(sent.codeLength()).isEqualTo(4);
        assertThat(sent.resendAfterSeconds()).isEqualTo(30);
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> auth.verifyOtp(new OtpVerifyRequest("0102486720", "9999", null), null, null))
                    .extracting(x -> ((ApiException) x).reason()).isEqualTo("OTP_INVALID");
        }
        assertThatThrownBy(() -> auth.verifyOtp(new OtpVerifyRequest("0102486720", "1234", null), null, null))
                .extracting(x -> ((ApiException) x).reason()).isEqualTo("RATE_LIMITED");
        // the code is gone now
        assertThatThrownBy(() -> auth.verifyOtp(new OtpVerifyRequest("0102486720", "1234", null), null, null))
                .isInstanceOf(com.dailymarket.identity.exception.IdentityExceptions.GoneException.class);
    }

    @Test
    void otpSignUpUsesTheGivenName() {
        props.setDevOtpCode("1234");
        when(users.findByPhone("+60102486720")).thenReturn(Optional.empty());
        auth.requestOtp("0102486720");
        auth.verifyOtp(new OtpVerifyRequest("0102486720", "1234", null, "Aina"), null, null);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("user"), eq(42L), eq(EventTypes.USER_REGISTERED), event.capture());
        assertThat(((UserRegisteredEvent) event.getValue()).fullName()).isEqualTo("Aina");
    }

    @Test
    void googleAuthorizationCodeIsExchanged() {
        when(google.exchange("auth-code", "http://localhost:5173/login"))
                .thenReturn(new SocialProfile("google", "sub-9", "g@example.com", true, "G"));
        when(socials.findByProviderAndProviderSubject("google", "sub-9")).thenReturn(Optional.empty());
        when(users.findByEmail("g@example.com")).thenReturn(Optional.empty());
        when(staff.findByEmail("g@example.com")).thenReturn(Optional.empty());

        var session = auth.social("google", new SocialLoginRequest(null, "auth-code", "http://localhost:5173/login", null), null, null);

        assertThat(session.isNewUser()).isTrue();
        verify(google, never()).verify(any());
    }

    @Test
    void unknownSocialProviderIs404AndMissingCodeIs400() {
        assertThatThrownBy(() -> auth.social("facebook", new SocialLoginRequest(null, "c", null, null), null, null))
                .extracting(x -> ((ApiException) x).code().name()).isEqualTo("NOT_FOUND");
        assertThatThrownBy(() -> auth.social("github", new SocialLoginRequest(null, null, null, null), null, null))
                .satisfies(x -> assertThat(((ApiException) x).fields()).containsKey("code"));
    }

    @Test
    void staffEmailCantUseSocialSignIn() {
        when(github.exchange("code", null)).thenReturn(new SocialProfile("github", "5", "admin@dailymarket.com.my", true, "A"));
        when(socials.findByProviderAndProviderSubject("github", "5")).thenReturn(Optional.empty());
        when(users.findByEmail("admin@dailymarket.com.my")).thenReturn(Optional.empty());
        when(staff.findByEmail("admin@dailymarket.com.my")).thenReturn(Optional.of(org.mockito.Mockito.mock(com.dailymarket.identity.domain.StaffMember.class)));
        assertThatThrownBy(() -> auth.social("github", new SocialLoginRequest(null, "code", null, null), null, null))
                .extracting(x -> ((ApiException) x).code().name()).isEqualTo("FORBIDDEN");
    }

    @Test
    void staffSessionCarriesExpandedPermissions() {
        var role = org.mockito.Mockito.mock(com.dailymarket.identity.domain.Role.class);
        when(role.isLocked()).thenReturn(false);
        when(role.getLabel()).thenReturn("Store manager");
        var member = org.mockito.Mockito.mock(com.dailymarket.identity.domain.StaffMember.class);
        when(member.getId()).thenReturn(7L);
        when(member.getPublicId()).thenReturn(UUID.randomUUID());
        when(member.getFullName()).thenReturn("Manager");
        when(member.getRole()).thenReturn(role);
        when(staff.permissionCodes(7L)).thenReturn(java.util.List.of("catalog", "customers", "orders"));

        var session = auth.staffSession(member, null, null);

        assertThat(session.admin()).isTrue();
        assertThat(session.user().role()).isEqualTo("Store manager");
        assertThat(session.user().permissions())
                .containsExactly("catalog", "products", "inventory", "customers", "reviews", "orders");
        ArgumentCaptor<TokenService.Principal> principal = ArgumentCaptor.forClass(TokenService.Principal.class);
        verify(tokens).issue(principal.capture(), any(), any());
        assertThat(principal.getValue().permissions()).contains("products", "reviews");
    }

    @Test
    void logoutWithoutTokenRevokesTheRefreshFamily() {
        auth.logout(com.dailymarket.platform.security.CurrentUser.anonymous(), "rt");
        verify(tokens).revokeFamily("rt");
    }
}