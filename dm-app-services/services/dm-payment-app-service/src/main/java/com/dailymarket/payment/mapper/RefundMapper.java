package com.dailymarket.payment.mapper;

import com.dailymarket.payment.domain.Refund;
import com.dailymarket.payment.dto.PaymentDtos.RefundItem;
import com.dailymarket.payment.dto.PaymentDtos.RefundRecord;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface RefundMapper {

    @Mapping(target = "id", source = "refundNumber")
    @Mapping(target = "to", expression = "java(refund.getDestination().dbValue())")
    @Mapping(target = "status", expression = "java(refund.getStatus().dbValue())")
    @Mapping(target = "at", source = "createdAt")
    RefundRecord toRecord(Refund refund);

    @Mapping(target = "id", source = "refundNumber")
    @Mapping(target = "to", expression = "java(refund.getDestination().dbValue())")
    @Mapping(target = "status", expression = "java(refund.getStatus().dbValue())")
    @Mapping(target = "at", source = "createdAt")
    RefundItem toItem(Refund refund);
}
