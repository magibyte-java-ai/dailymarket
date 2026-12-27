package com.dailymarket.pricing.mapper;

import com.dailymarket.pricing.domain.Coupon;
import com.dailymarket.pricing.domain.CouponText;
import com.dailymarket.pricing.dto.AdminCouponView;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface CouponMapper {

    @Mapping(target = "code", source = "c.code")
    @Mapping(target = "title", source = "c.title")
    @Mapping(target = "label", source = "c.label")
    @Mapping(target = "type", expression = "java(com.dailymarket.pricing.service.CouponService.apiType(c.getDiscountType()))")
    @Mapping(target = "value", source = "c.discountValue")
    @Mapping(target = "min", source = "c.minSpend")
    @Mapping(target = "maxDiscount", source = "c.maxDiscount")
    @Mapping(target = "maxUses", source = "c.maxUsesPerCustomer")
    @Mapping(target = "maxUsesTotal", source = "c.maxUsesTotal")
    @Mapping(target = "firstOrderOnly", source = "c.firstOrderOnly")
    @Mapping(target = "startsOn", source = "c.startsOn")
    @Mapping(target = "expiresAt", source = "c.expiresOn")
    @Mapping(target = "used", source = "used")
    @Mapping(target = "custom", expression = "java(!c.isBuiltIn())")
    @Mapping(target = "active", source = "c.active")
    @Mapping(target = "state", source = "state")
    @Mapping(target = "translations", source = "c.translations")
    AdminCouponView toAdmin(Coupon c, int used, String state);

    AdminCouponView.TextDto toText(CouponText text);
}
