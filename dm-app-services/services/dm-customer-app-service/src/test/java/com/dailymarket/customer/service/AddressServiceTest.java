package com.dailymarket.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.customer.client.DeliveryClient;
import com.dailymarket.customer.domain.CustomerAddress;
import com.dailymarket.customer.domain.CustomerProfile;
import com.dailymarket.customer.dto.AddressDtos.AddressInput;
import com.dailymarket.customer.mapper.AddressMapper;
import com.dailymarket.customer.repository.CustomerAddressRepository;
import com.dailymarket.customer.repository.CustomerProfileRepository;
import com.dailymarket.platform.error.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

class AddressServiceTest {

    CustomerProfileRepository profiles = mock(CustomerProfileRepository.class);
    CustomerAddressRepository repo = mock(CustomerAddressRepository.class);
    DeliveryClient delivery = mock(DeliveryClient.class);
    AddressService service;
    List<CustomerAddress> book = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new AddressService(repo, new ProfileLookup(profiles), Mappers.getMapper(AddressMapper.class), delivery);
        when(profiles.findById(1L)).thenReturn(Optional.of(new CustomerProfile(1L)));
        when(repo.findByCustomerIdOrderByCreatedAtAscIdAsc(1L)).thenReturn(book);
        when(repo.saveAndFlush(any())).thenAnswer(i -> {
            CustomerAddress a = i.getArgument(0);
            if (a.getId() == null) ReflectionTestUtils.setField(a, "id", 100L + book.size());
            if (a.getPublicId() == null) ReflectionTestUtils.setField(a, "publicId", UUID.randomUUID());
            return a;
        });
        when(delivery.zoneFor(any(), any())).thenReturn(Optional.of(new DeliveryClient.ZoneRef("klang-valley", "Klang Valley")));
    }

    static AddressInput input(String label, Boolean preferred) {
        return new AddressInput(label, "John Daily", "012-345 6789", "1 Jalan Ampang", null, "Kuala Lumpur", "Kuala Lumpur", "50450",
                preferred, null, null);
    }

    CustomerAddress existing(long id, String label, boolean preferred) {
        CustomerAddress a = new CustomerAddress(1L);
        ReflectionTestUtils.setField(a, "id", id);
        ReflectionTestUtils.setField(a, "publicId", UUID.randomUUID());
        a.setLabel(label);
        a.setDefaultAddress(preferred);
        book.add(a);
        when(repo.findByPublicIdAndCustomerId(a.getPublicId(), 1L)).thenReturn(Optional.of(a));
        return a;
    }

    @Test
    void storefrontFieldRulesAreReportedTogether() {
        var bad = new AddressInput("", "x", "0312345678", "x", null, "KL", "Atlantis", "5048", null, null, null);
        assertThatThrownBy(() -> service.save(1L, "new", bad)).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fields())
                .containsEntry("label", "Required")
                .containsEntry("phone", "Enter a valid Malaysian mobile number")
                .containsEntry("state", "Choose a Malaysian state")
                .containsEntry("postcode", "Postcode should be 5 digits"));
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void firstAddressIsPreferredAndCarriesTheZone() {
        var saved = service.save(1L, "new", input("Home", null));
        assertThat(saved.created()).isTrue();
        assertThat(saved.address().preferred()).isTrue();
        assertThat(saved.address().line2()).isEmpty();
        assertThat(saved.address().zone().name()).isEqualTo("Klang Valley");
    }

    @Test
    void labelsAreUniqueIgnoringCaseAndTheBookHoldsTen() {
        existing(1, "Home", true);
        assertThatThrownBy(() -> service.save(1L, "new", input("HOME", null)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.reason()).isEqualTo("LABEL_TAKEN");
                    assertThat(e.fields()).containsKey("label");
                });
        for (int i = 2; i <= 10; i++) existing(i, "A" + i, false);
        assertThatThrownBy(() -> service.save(1L, "new", input("Office", null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("TOO_MANY_ADDRESSES"));
    }

    @Test
    void untickingThePreferredAddressKeepsItPreferred() {
        CustomerAddress home = existing(1, "Home", true);
        var saved = service.save(1L, home.getPublicId().toString(), input("Home", false));
        assertThat(saved.address().preferred()).isTrue();
    }

    @Test
    void tickingAnotherMovesThePreferredFlag() {
        existing(1, "Home", true);
        CustomerAddress office = existing(2, "Office", false);
        var saved = service.save(1L, office.getPublicId().toString(), input("Office", true));
        assertThat(saved.address().preferred()).isTrue();
        verify(repo).clearDefault(1L, 2L);
    }

    @Test
    void deletingThePreferredPromotesTheOldestRemaining() {
        CustomerAddress home = existing(1, "Home", true);
        CustomerAddress office = existing(2, "Office", false);
        when(repo.findFirstByCustomerIdOrderByCreatedAtAscIdAsc(1L)).thenReturn(Optional.of(office));
        var res = service.delete(1L, home.getPublicId().toString());
        assertThat(res.preferredAddressId()).isEqualTo(office.getPublicId().toString());
        assertThat(office.isDefaultAddress()).isTrue();
    }

    @Test
    void unknownAddressIs404BeforeValidation() {
        when(repo.findByPublicIdAndCustomerId(any(), anyLong())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.save(1L, UUID.randomUUID().toString(), input("", null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("NOT_FOUND"));
    }

    @Test
    void malaysianMobilesNormalise() {
        assertThat(CustomerRules.normalizeMyPhone("+60 12-345 6789")).isEqualTo("0123456789");
        assertThat(CustomerRules.normalizeMyPhone("123456789")).isEqualTo("0123456789");
        assertThat(CustomerRules.normalizeMyPhone("0312345678")).isNull();
    }
}
