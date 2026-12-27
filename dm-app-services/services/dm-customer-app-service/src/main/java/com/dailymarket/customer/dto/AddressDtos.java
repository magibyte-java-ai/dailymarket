package com.dailymarket.customer.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

public final class AddressDtos {
    private AddressDtos() {}

    /** Checked by CustomerRules#address (all bad fields in one 400, the storefront's messages). */
    public record AddressInput(
            String label, String fullName, String phone, String line1, String line2, String city, String state,
            String postcode, Boolean preferred, BigDecimal lat, BigDecimal lng) {}

    /** Address of the api-spec. line2 is "" when empty; zone is resolved by dm-delivery-app-service (null when unknown). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record AddressResponse(
            String id, String label, String fullName, String phone, String line1, String line2, String city,
            String state, String postcode, boolean preferred, Zone zone) {

        public AddressResponse {
            if (line2 == null) line2 = "";
        }

        public AddressResponse withZone(Zone z) {
            return new AddressResponse(id, label, fullName, phone, line1, line2, city, state, postcode, preferred, z);
        }
    }

    public record Zone(String id, String name) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record DeleteAddressResponse(String deleted, String preferredAddressId) {}
}
