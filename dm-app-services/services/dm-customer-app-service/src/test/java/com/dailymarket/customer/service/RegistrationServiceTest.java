package com.dailymarket.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.customer.config.CustomerProperties;
import com.dailymarket.customer.repository.ConsentRepository;
import com.dailymarket.customer.repository.RegistrationRepository;
import com.dailymarket.platform.events.IdentityEvents.UserRegisteredEvent;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RegistrationServiceTest {

    RegistrationRepository repo = mock(RegistrationRepository.class);
    ConsentRepository consents = mock(ConsentRepository.class);
    RegistrationService service = new RegistrationService(repo, consents, new CustomerProperties("privacy-v2", "cookies-v1", null, false));

    UserRegisteredEvent event(String lang) {
        return new UserRegisteredEvent(7L, UUID.randomUUID(), "a@b.com", "0123456789", "Priya Sharma", lang, "password", null, Instant.now());
    }

    @Test
    void newUserGetsProfileConsentsAndPreferences() {
        when(repo.insertProfile(7L, "Priya Sharma", "en")).thenReturn(true);
        assertThat(service.onUserRegistered(event("fr"))).isTrue();   // unknown language falls back to en
        verify(consents, times(2)).save(any());
        verify(repo, times(12)).insertPreference(eq(7L), anyString(), anyString(), anyBoolean());
        verify(repo).insertPreference(7L, "order", "email", true);
        verify(repo).insertPreference(7L, "promo", "email", false);
    }

    @Test
    void redeliveryOfAnExistingProfileChangesNothing() {
        when(repo.insertProfile(anyLong(), any(), any())).thenReturn(false);
        assertThat(service.onUserRegistered(event("ms"))).isFalse();
        verify(consents, never()).save(any());
        verify(repo, never()).insertPreference(anyLong(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void displayNameIsFirstNameAndInitial() {
        assertThat(RegistrationRepository.displayName("Priya Sharma")).isEqualTo("Priya S.");
        assertThat(RegistrationRepository.displayName("Cher")).isEqualTo("Cher");
        assertThat(RegistrationRepository.displayName(" ")).isNull();
    }
}
