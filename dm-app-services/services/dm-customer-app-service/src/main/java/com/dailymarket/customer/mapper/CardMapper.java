package com.dailymarket.customer.mapper;

import com.dailymarket.customer.domain.PaymentCard;
import com.dailymarket.customer.dto.AccountDtos.CardResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface CardMapper {

    @Mapping(target = "id", source = "publicId")
    @Mapping(target = "brand", expression = "java(brandLabel(card.getBrand()))")
    @Mapping(target = "exp", expression = "java(expiry(card))")
    @Mapping(target = "isDefault", source = "defaultCard")
    CardResponse toResponse(PaymentCard card);

    default String brandLabel(String brand) {
        if (brand == null) return null;
        return switch (brand) {
            case "visa" -> "Visa";
            case "mastercard" -> "Mastercard";
            case "amex" -> "American Express";
            case "unionpay" -> "UnionPay";
            default -> brand;
        };
    }

    /** "08/28" */
    default String expiry(PaymentCard card) {
        return String.format("%02d/%02d", card.getExpiryMonth(), card.getExpiryYear() % 100);
    }
}
