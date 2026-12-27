package com.dailymarket.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.customer.client.IdentityClient;
import com.dailymarket.customer.client.OrderClient;
import com.dailymarket.customer.config.CustomerProperties;
import com.dailymarket.customer.service.export.ExportStorage;
import com.dailymarket.customer.domain.CustomerProfile;
import com.dailymarket.customer.domain.DataExportRequest;
import com.dailymarket.customer.dto.AccountDtos.DeleteAccountRequest;
import com.dailymarket.customer.dto.AccountDtos.UpdateMeRequest;
import com.dailymarket.customer.mapper.CardMapper;
import com.dailymarket.customer.repository.ConsentRepository;
import com.dailymarket.customer.repository.ConsentStateRepository;
import com.dailymarket.customer.repository.CookieConsentRepository;
import com.dailymarket.customer.repository.CustomerAddressRepository;
import com.dailymarket.customer.repository.CustomerNoteRepository;
import com.dailymarket.customer.repository.CustomerProfileRepository;
import com.dailymarket.customer.repository.DataExportRequestRepository;
import com.dailymarket.customer.repository.EinvoiceProfileRepository;
import com.dailymarket.customer.repository.PaymentCardRepository;
import com.dailymarket.customer.repository.RegistrationRepository;
import com.dailymarket.customer.repository.WishlistItemRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.CustomerEvents.CustomerDeletedEvent;
import com.dailymarket.platform.events.CustomerEvents.CustomerProfileChangedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class AccountServiceTest {

    final Clock clock = Clock.fixed(Instant.parse("2026-11-28T00:00:00Z"), ZoneOffset.UTC);
    CustomerProfileRepository profiles = mock(CustomerProfileRepository.class);
    CustomerAddressRepository addresses = mock(CustomerAddressRepository.class);
    ConsentStateRepository consentStates = mock(ConsentStateRepository.class);
    DataExportRequestRepository exports = mock(DataExportRequestRepository.class);
    WishlistItemRepository wishlist = mock(WishlistItemRepository.class);
    PaymentCardRepository cards = mock(PaymentCardRepository.class);
    CookieConsentRepository cookies = mock(CookieConsentRepository.class);
    EinvoiceProfileRepository einvoices = mock(EinvoiceProfileRepository.class);
    CustomerNoteRepository notes = mock(CustomerNoteRepository.class);
    RegistrationRepository registration = mock(RegistrationRepository.class);
    OutboxPublisher outbox = mock(OutboxPublisher.class);
    IdentityClient identity = mock(IdentityClient.class);
    OrderClient orders = mock(OrderClient.class);
    ExportStorage storage = mock(ExportStorage.class);
    AccountService service;
    CustomerProfile john;

    @BeforeEach
    void setUp() {
        CustomerProperties props = new CustomerProperties("privacy-v2", "cookies-v1", null, false);
        service = new AccountService(new ProfileLookup(profiles), addresses, mock(ConsentRepository.class), consentStates,
                cookies, einvoices, cards, exports, wishlist, notes, registration, mock(CardMapper.class),
                new FieldCipher(props), outbox, props, identity, orders, storage, clock);
        john = new CustomerProfile(1L);
        john.setFullName("John Daily");
        john.setLocationName("Mont Kiara");
        when(profiles.findById(1L)).thenReturn(Optional.of(john));
        when(consentStates.findById(any())).thenReturn(Optional.empty());
        when(addresses.findFirstByCustomerIdAndDefaultAddressTrue(any())).thenReturn(Optional.empty());
        when(einvoices.findById(any())).thenReturn(Optional.empty());
        when(notes.findByCustomerIdOrderByCreatedAtDescIdDesc(any())).thenReturn(List.of());
    }

    @Test
    void credentialsAreForwardedToIdentityWithANormalisedMobile() {
        when(identity.updateCredentials(eq(1L), any())).thenReturn(new IdentityClient.UserContact(1L, "a@b.com", "0123456789", true, null));
        var me = service.update(1L, new UpdateMeRequest(null, null, null, null, "a@b.com", "+60 12-345 6789", null, null));
        ArgumentCaptor<IdentityClient.CredentialsChange> change = ArgumentCaptor.forClass(IdentityClient.CredentialsChange.class);
        verify(identity).updateCredentials(eq(1L), change.capture());
        assertThat(change.getValue().phone()).isEqualTo("0123456789");
        assertThat(change.getValue().password()).isNull();
        assertThat(me.email()).isEqualTo("a@b.com");
        assertThat(me.hasPassword()).isTrue();
        verify(outbox, never()).publish(any(), any(), any(), any());
    }

    @Test
    void profileFieldsAreValidatedTogether() {
        assertThatThrownBy(() -> service.update(1L, new UpdateMeRequest(" ", null, "fr", null, "nope", "123", null, "short")))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fields())
                        .containsEntry("name", "Full name is required")
                        .containsEntry("email", "Enter a valid email address")
                        .containsEntry("phone", "Enter a valid Malaysian mobile number")
                        .containsEntry("lang", "Choose English, 中文 or Bahasa Melayu")
                        .containsEntry("password", "Password must be at least 8 characters"));
        verify(identity, never()).updateCredentials(any(), any());
    }

    @Test
    void pdpaConsentCantBeWithdrawn() {
        assertThatThrownBy(() -> service.saveConsents(1L, new com.dailymarket.customer.dto.AccountDtos.ConsentsRequest(false, true)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("PDPA_REQUIRED"));
        var c = service.saveConsents(1L, new com.dailymarket.customer.dto.AccountDtos.ConsentsRequest(null, true));
        assertThat(c.pdpa()).isTrue();
        assertThat(c.marketing()).isTrue();
        assertThat(c.at()).isNotNull();
    }

    @Test
    void guestCookieChoiceWithoutDeviceIsEchoed() {
        var r = service.saveCookies(com.dailymarket.platform.security.CurrentUser.anonymous(), null,
                new com.dailymarket.customer.dto.AccountDtos.CookieRequest(null, true, null, null));
        assertThat(r.saved()).isTrue();
        assertThat(r.essential()).isTrue();
        assertThat(r.analytics()).isTrue();
        assertThat(r.marketing()).isFalse();
        verify(cookies, never()).save(any());
    }

    @Test
    void einvoiceNeedsAnLhdnTin() {
        assertThatThrownBy(() -> service.saveEinvoice(1L, new com.dailymarket.customer.dto.AccountDtos.EinvoiceRequest("Co", "12345", null, "x@y.com", null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fields()).containsKey("tin"));
        when(einvoices.save(any())).thenAnswer(i -> i.getArgument(0));
        var saved = service.saveEinvoice(1L, new com.dailymarket.customer.dto.AccountDtos.EinvoiceRequest(" Co ", "ig12345678090", null, "x@y.com", null));
        assertThat(saved.tin()).isEqualTo("IG12345678090");
        assertThat(saved.idNo()).isEmpty();
    }

    @Test
    void renamePublishesProfileChangedAndRecomputesDisplayName() {
        var me = service.update(1L, new UpdateMeRequest("Johnny Daily Walker", null, "zh", null, null, null, null, null));
        assertThat(me.name()).isEqualTo("Johnny Daily Walker");
        assertThat(me.displayName()).isEqualTo("Johnny W.");
        assertThat(me.lang()).isEqualTo("zh");
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("customer"), eq(1L), eq(EventTypes.CUSTOMER_PROFILE_CHANGED), event.capture());
        assertThat(((CustomerProfileChangedEvent) event.getValue()).language()).isEqualTo("zh");
    }

    @Test
    void unchangedUpdatePublishesNothing() {
        service.update(1L, new UpdateMeRequest("John Daily", null, "en", null, null, null, null, null));
        verify(outbox, never()).publish(any(), any(), any(), any());
    }

    @Test
    void deleteAnonymisesAndPublishesCustomerDeleted() {
        when(orders.stats(any())).thenReturn(Optional.of(java.util.Map.of(1L, new OrderClient.OrderStats(1L, 3, java.math.BigDecimal.TEN, null))));
        var res = service.delete(1L, new DeleteAccountRequest("moving away", "secret123"));
        assertThat(res.deleted()).isTrue();
        assertThat(res.ordersAnonymised()).isEqualTo(3);
        verify(identity).verifyPassword(1L, "secret123");
        assertThat(john.getFullName()).isNull();
        assertThat(john.getLocationName()).isNull();
        assertThat(john.getDeletedAt()).isNotNull();
        assertThat(john.getDeletionReason()).isEqualTo("moving away");
        verify(addresses).deleteByCustomer(1L);
        verify(wishlist).deleteByCustomer(1L);
        verify(cards).deleteByCustomer(1L);
        verify(registration).deletePreferences(1L);
        verify(outbox).publish(eq("customer"), eq(1L), eq(EventTypes.CUSTOMER_DELETED), any(CustomerDeletedEvent.class));
    }

    @Test
    void deletedAccountsAreGone() {
        john.setDeletedAt(OffsetDateTime.now(clock));
        assertThatThrownBy(() -> service.me(1L)).isInstanceOf(ApiException.class).hasMessageContaining("not found");
    }

    @Test
    void exportReusesADownloadableFile() {
        DataExportRequest ready = new DataExportRequest(1L);
        ready.setStatus("ready");
        ready.setFileUrl("https://cdn/x.json");
        ready.setExpiresAt(OffsetDateTime.now(clock).plusDays(3));
        when(exports.findFirstByCustomerIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.of(ready));
        var res = service.export(1L);
        assertThat(res.status()).isEqualTo("ready");
        assertThat(res.url()).isEqualTo("https://cdn/x.json");
        verify(exports, never()).saveAndFlush(any());
    }

    @Test
    void expiredExportQueuesANewRequest() {
        DataExportRequest old = new DataExportRequest(1L);
        old.setStatus("ready");
        old.setFileUrl("https://cdn/x.json");
        old.setExpiresAt(OffsetDateTime.now(clock).minusDays(1));
        when(exports.findFirstByCustomerIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.of(old));
        when(exports.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        var res = service.export(1L);
        assertThat(res.status()).isEqualTo("processing");
        verify(exports).saveAndFlush(any());
        assertThat(res.url()).isNull();
    }

    @Test
    void internalViewCarriesTheLocation() {
        john.setLocationPostcode("50480");
        var view = service.internal(1L);
        assertThat(view.location().postcode()).isEqualTo("50480");
        assertThat(view.location().label()).isEqualTo("Mont Kiara");
        assertThat(view.location().zoneId()).isNull();
        john.setLocationName(null);
        john.setLocationPostcode(null);
        assertThat(service.internal(1L).location()).isNull();
    }

    @Test
    void setLocationUpdatesColumnsAndClearsStaleArea() {
        john.setLocationPostcode("50480");
        john.setLocationArea("Kuala Lumpur");
        service.setLocation(1L, new com.dailymarket.customer.dto.AccountDtos.LocationRequest("50480", "A", "Home KL"));
        assertThat(john.getLocationName()).isEqualTo("Home KL");
        assertThat(john.getLocationArea()).isEqualTo("Kuala Lumpur");   // same postcode: area kept
        service.setLocation(1L, new com.dailymarket.customer.dto.AccountDtos.LocationRequest("47301", "B", "Ara Damansara"));
        assertThat(john.getLocationPostcode()).isEqualTo("47301");
        assertThat(john.getLocationArea()).isNull();
        service.setLocation(1L, new com.dailymarket.customer.dto.AccountDtos.LocationRequest(null, null, null));
        assertThat(john.getLocationPostcode()).isNull();
        assertThat(john.getLocationName()).isNull();
    }

    @Test
    void setLocationNeverCreatesAProfile() {
        when(profiles.findById(42L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.setLocation(42L, new com.dailymarket.customer.dto.AccountDtos.LocationRequest("50480", null, "x")))
                .isInstanceOf(ApiException.class).hasMessageContaining("not found");
        verify(profiles, never()).save(any());
    }

    @Test
    void cipherRoundTripsAndReadsSampleRows() {
        FieldCipher cipher = new FieldCipher(new CustomerProperties("p", "c", null, false));
        assertThat(cipher.decrypt(cipher.encrypt("C1234567890"))).isEqualTo("C1234567890");
        assertThat(cipher.decrypt("SAMPLE-ENCRYPTED:IG1".getBytes())).isEqualTo("IG1");
        assertThatThrownBy(() -> new FieldCipher(new CustomerProperties("p", "c", "", true))).isInstanceOf(IllegalStateException.class);
        ReflectionTestUtils.getField(cipher, "key");
    }
}
