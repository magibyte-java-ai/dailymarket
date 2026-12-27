package com.dailymarket.customer.service;

import com.dailymarket.customer.client.DeliveryClient;
import com.dailymarket.customer.domain.CustomerAddress;
import com.dailymarket.customer.dto.AddressDtos.AddressInput;
import com.dailymarket.customer.dto.AddressDtos.AddressResponse;
import com.dailymarket.customer.dto.AddressDtos.DeleteAddressResponse;
import com.dailymarket.customer.dto.AddressDtos.Zone;
import com.dailymarket.customer.mapper.AddressMapper;
import com.dailymarket.customer.repository.CustomerAddressRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The address book (storefront rules). Address ids in the API are the rows' public_id; {@code PUT /me/addresses/new}
 * creates. Listed in the order they were added. Up to 10 addresses (409 TOO_MANY_ADDRESSES), labels unique per
 * customer ignoring case (409 LABEL_TAKEN with fields.label). One preferred address: the first one is always
 * preferred, ticking another moves the flag, unticking the preferred one keeps it preferred (there must be one), and
 * deleting it promotes the oldest remaining address.
 *
 * <p>Zone ("live zone hint"): resolved at read time per postcode by dm-delivery-app-service ({@code POST
 * /internal/delivery/fee}); null when the postcode is outside the delivery zones or delivery is unavailable.
 */
@Service
public class AddressService {

    public static final String NEW = "new";
    /** customer_addresses.phone CHECK; other accepted spellings are stored normalised (01xxxxxxxx). */
    private static final Pattern DB_PHONE = Pattern.compile("^\\+?[0-9 -]{9,15}$");

    private final CustomerAddressRepository addresses;
    private final ProfileLookup lookup;
    private final AddressMapper mapper;
    private final DeliveryClient delivery;

    public AddressService(CustomerAddressRepository addresses, ProfileLookup lookup, AddressMapper mapper, DeliveryClient delivery) {
        this.addresses = addresses;
        this.lookup = lookup;
        this.mapper = mapper;
        this.delivery = delivery;
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> list(Long customerId) {
        lookup.active(customerId);
        return withZones(customerId, listWithoutZones(customerId));
    }

    /** Used by the admin customer page and the data export too (no zone lookups there). */
    @Transactional(readOnly = true)
    public List<AddressResponse> listWithoutZones(Long customerId) {
        return addresses.findByCustomerIdOrderByCreatedAtAscIdAsc(customerId).stream().map(mapper::toResponse).toList();
    }

    public record Saved(AddressResponse address, boolean created) {}

    @Transactional
    public Saved save(Long customerId, String id, AddressInput input) {
        lookup.active(customerId);
        boolean created = NEW.equalsIgnoreCase(id);
        List<CustomerAddress> book = addresses.findByCustomerIdOrderByCreatedAtAscIdAsc(customerId);
        CustomerAddress a = created ? new CustomerAddress(customerId)
                : addresses.findByPublicIdAndCustomerId(AccountService.parseUuid(id, "address"), customerId)
                        .orElseThrow(() -> ApiException.notFound("Address", id));
        Map<String, String> fields = CustomerRules.address(input);
        if (!fields.isEmpty()) throw ApiException.validation(fields);
        AddressInput in = normalise(input);
        boolean labelTaken = book.stream().anyMatch(x -> !x.getId().equals(a.getId()) && x.getLabel().equalsIgnoreCase(in.label()));
        if (labelTaken) {
            String msg = "You already have an address called “" + in.label() + "”";
            throw new ApiException(ErrorCode.CONFLICT, "LABEL_TAKEN", msg, Map.of("label", msg));
        }
        if (created && book.size() >= CustomerRules.MAX_ADDRESSES) {
            throw ApiException.conflict("TOO_MANY_ADDRESSES", "You can save up to " + CustomerRules.MAX_ADDRESSES + " addresses.");
        }
        mapper.update(a, in);
        boolean anotherPreferred = book.stream().anyMatch(x -> x.isDefaultAddress() && !x.getId().equals(a.getId()));
        boolean makePreferred = Boolean.TRUE.equals(input.preferred()) || a.isDefaultAddress() || !anotherPreferred;
        if (makePreferred && !a.isDefaultAddress()) {
            addresses.clearDefault(customerId, a.getId() == null ? -1L : a.getId());
            a.setDefaultAddress(true);
        }
        CustomerAddress saved = addresses.saveAndFlush(a);
        return new Saved(withZone(customerId, mapper.toResponse(saved), new HashMap<>()), created);
    }

    @Transactional
    public DeleteAddressResponse delete(Long customerId, String id) {
        lookup.active(customerId);
        CustomerAddress a = addresses.findByPublicIdAndCustomerId(AccountService.parseUuid(id, "address"), customerId)
                .orElseThrow(() -> ApiException.notFound("Address", id));
        boolean wasDefault = a.isDefaultAddress();
        addresses.delete(a);
        addresses.flush();
        Optional<CustomerAddress> preferred = wasDefault
                ? addresses.findFirstByCustomerIdOrderByCreatedAtAscIdAsc(customerId).map(next -> {
                    next.setDefaultAddress(true);
                    return next;
                })
                : addresses.findFirstByCustomerIdAndDefaultAddressTrue(customerId);
        return new DeleteAddressResponse(id, preferred.map(CustomerAddress::getPublicId).map(UUID::toString).orElse(null));
    }

    private List<AddressResponse> withZones(Long customerId, List<AddressResponse> list) {
        Map<String, Optional<Zone>> cache = new HashMap<>();
        return list.stream().map(a -> withZone(customerId, a, cache)).toList();
    }

    private AddressResponse withZone(Long customerId, AddressResponse a, Map<String, Optional<Zone>> cache) {
        Optional<Zone> z = cache.computeIfAbsent(a.postcode(), pc -> delivery.zoneFor(customerId, pc)
                .map(ref -> new Zone(ref.id(), ref.name() != null ? ref.name() : ref.id())));
        return a.withZone(z.orElse(null));
    }

    static AddressInput normalise(AddressInput in) {
        String phone = in.phone().strip();
        if (!DB_PHONE.matcher(phone).matches()) phone = CustomerRules.normalizeMyPhone(phone);
        return new AddressInput(in.label().strip(), in.fullName().strip(), phone, in.line1().strip(),
                in.line2() == null || in.line2().isBlank() ? null : in.line2().strip(), in.city().strip(), in.state().strip(),
                in.postcode().strip(), in.preferred(), in.lat(), in.lng());
    }
}
