package com.dailymarket.customer.mapper;

import com.dailymarket.customer.domain.CustomerAddress;
import com.dailymarket.customer.dto.AddressDtos.AddressInput;
import com.dailymarket.customer.dto.AddressDtos.AddressResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper
public interface AddressMapper {

    @Mapping(target = "id", source = "publicId")
    @Mapping(target = "fullName", source = "recipientName")
    @Mapping(target = "line1", source = "addressLine1")
    @Mapping(target = "line2", source = "addressLine2")
    @Mapping(target = "preferred", source = "defaultAddress")
    @Mapping(target = "zone", ignore = true)
    AddressResponse toResponse(CustomerAddress address);

    /** Copies the editable fields; the preferred flag is handled by the service (one default per customer). */
    @Mapping(target = "recipientName", source = "fullName")
    @Mapping(target = "addressLine1", source = "line1")
    @Mapping(target = "addressLine2", source = "line2")
    @Mapping(target = "latitude", source = "lat")
    @Mapping(target = "longitude", source = "lng")
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "publicId", ignore = true)
    @Mapping(target = "customerId", ignore = true)
    @Mapping(target = "defaultAddress", ignore = true)
    void update(@MappingTarget CustomerAddress address, AddressInput input);
}
