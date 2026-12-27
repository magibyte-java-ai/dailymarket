package com.dailymarket.delivery.mapper;

import com.dailymarket.delivery.domain.Driver;
import com.dailymarket.delivery.domain.PickupStore;
import com.dailymarket.delivery.dto.DeliverySettingsDto;
import com.dailymarket.delivery.dto.PickupStoresResponse;
import com.dailymarket.delivery.dto.TrackingInfo;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface DeliveryMapper {

    @Mapping(target = "id", source = "code")
    @Mapping(target = "hours", source = "openingHours")
    PickupStoresResponse.StoreView toStoreView(PickupStore store);

    @Mapping(target = "id", source = "code")
    @Mapping(target = "hours", source = "openingHours")
    DeliverySettingsDto.StoreDto toStoreDto(PickupStore store);

    @Mapping(target = "id", expression = "java(driver.apiId())")
    @Mapping(target = "name", source = "fullName")
    @Mapping(target = "photo", source = "photoUrl")
    TrackingInfo.DriverView toDriverView(Driver driver);
}