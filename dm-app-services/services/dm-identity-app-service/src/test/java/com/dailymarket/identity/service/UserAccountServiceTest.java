package com.dailymarket.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dailymarket.identity.domain.StaffMember;
import com.dailymarket.identity.domain.User;
import com.dailymarket.identity.dto.AdminDtos.CredentialsRequest;
import com.dailymarket.identity.repository.PasswordResetTokenRepository;
import com.dailymarket.identity.repository.SocialLoginRepository;
import com.dailymarket.identity.repository.StaffRepository;
import com.dailymarket.identity.repository.UserRepository;
import com.dailymarket.platform.error.ApiException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** The internal credential API dm-customer-app-service uses for My Account. */
class UserAccountServiceTest {

    UserRepository users = mock(UserRepository.class);
    StaffRepository staff = mock(StaffRepository.class);
    BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    UserAccountService service;
    User john;

    @BeforeEach
    void setUp() {
        service = new UserAccountService(users, mock(SocialLoginRepository.class), mock(PasswordResetTokenRepository.class),
                mock(TokenService.class), staff, passwords);
        john = User.withEmail("john@example.com");
        ReflectionTestUtils.setField(john, "id", 1L);
        john.setPhone("+60102486720");
        john.setPasswordHash(passwords.encode("password123"));
        when(users.findById(1L)).thenReturn(Optional.of(john));
        when(users.findByEmail(any())).thenReturn(Optional.empty());
        when(users.findByPhone(any())).thenReturn(Optional.empty());
        when(staff.findByEmail(any())).thenReturn(Optional.empty());
    }

    @Test
    void lookupAndByEmail() {
        when(users.findAllById(any())).thenReturn(List.of(john));
        var list = service.lookup(List.of(1L, 1L, 99L));
        assertThat(list).singleElement().satisfies(v -> {
            assertThat(v.userId()).isEqualTo(1L);
            assertThat(v.hasPassword()).isTrue();
            assertThat(v.phone()).isEqualTo("+60102486720");
        });
        when(users.findByEmail("JOHN@example.com")).thenReturn(Optional.of(john));
        assertThat(service.byEmail(" JOHN@example.com ").email()).isEqualTo("john@example.com");
        assertThatThrownBy(() -> service.byEmail("nobody@example.com"))
                .extracting(e -> ((ApiException) e).code().name()).isEqualTo("NOT_FOUND");
    }

    @Test
    void changingPasswordNeedsTheCurrentOne() {
        assertThatThrownBy(() -> service.updateCredentials(1L, new CredentialsRequest(null, null, "wrong", "newpassword1")))
                .satisfies(e -> {
                    ApiException a = (ApiException) e;
                    assertThat(a.code().name()).isEqualTo("FORBIDDEN");
                    assertThat(a.reason()).isEqualTo("WRONG_PASSWORD");
                    assertThat(a.fields()).containsKey("currentPassword");
                });
        service.updateCredentials(1L, new CredentialsRequest(null, null, "password123", "newpassword1"));
        assertThat(passwords.matches("newpassword1", john.getPasswordHash())).isTrue();
    }

    @Test
    void accountWithoutPasswordCanSetOne() {
        john.setPasswordHash(null);
        var v = service.updateCredentials(1L, new CredentialsRequest(null, null, null, "firstpass1"));
        assertThat(v.hasPassword()).isTrue();
    }

    @Test
    void emailAndPhoneMustBeFree() {
        User other = User.withEmail("nur@example.com");
        ReflectionTestUtils.setField(other, "id", 2L);
        when(users.findByEmail("nur@example.com")).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service.updateCredentials(1L, new CredentialsRequest("nur@example.com", null, null, null)))
                .satisfies(e -> {
                    assertThat(((ApiException) e).reason()).isEqualTo("EMAIL_TAKEN");
                    assertThat(((ApiException) e).fields()).containsKey("email");
                });
        when(staff.findByEmail("aina@dailymarket.com.my")).thenReturn(Optional.of(mock(StaffMember.class)));
        assertThatThrownBy(() -> service.updateCredentials(1L, new CredentialsRequest("aina@dailymarket.com.my", null, null, null)))
                .extracting(e -> ((ApiException) e).reason()).isEqualTo("EMAIL_TAKEN");
        when(users.findByPhone("+60123456789")).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service.updateCredentials(1L, new CredentialsRequest(null, "0123456789", null, null)))
                .satisfies(e -> {
                    assertThat(((ApiException) e).reason()).isEqualTo("PHONE_TAKEN");
                    assertThat(((ApiException) e).fields()).containsKey("phone");
                });
    }

    @Test
    void phoneIsStoredInE164AndEmailChanges() {
        var v = service.updateCredentials(1L, new CredentialsRequest("john.new@example.com", "0198765432", null, null));
        assertThat(v.email()).isEqualTo("john.new@example.com");
        assertThat(v.phone()).isEqualTo("+60198765432");
    }

    @Test
    void verifyPassword() {
        service.verifyPassword(1L, "password123");
        assertThatThrownBy(() -> service.verifyPassword(1L, "nope"))
                .satisfies(e -> {
                    assertThat(((ApiException) e).reason()).isEqualTo("WRONG_PASSWORD");
                    assertThat(((ApiException) e).fields()).containsKey("password");
                });
        john.setPasswordHash(null);
        service.verifyPassword(1L, "anything");   // no password set: OK
    }
}
