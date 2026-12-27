package com.dailymarket.order.mapper;

import com.dailymarket.order.domain.OrderAdjustment;
import com.dailymarket.order.domain.OrderItemDetailView;
import com.dailymarket.order.domain.OrderNote;
import com.dailymarket.order.domain.OrderStatusHistory;
import com.dailymarket.order.dto.OrderDtos.AdjustmentView;
import com.dailymarket.order.dto.OrderDtos.HistoryView;
import com.dailymarket.order.dto.OrderDtos.NoteView;
import com.dailymarket.order.dto.OrderDtos.OrderItemView;
import java.util.Arrays;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Entity → API record mappings (MapStruct, Spring component). */
@Mapper
public interface OrderMapper {

    @Mapping(target = "productId", source = "productSlug")
    @Mapping(target = "name", source = "productName")
    @Mapping(target = "image", source = "imageUrl")
    @Mapping(target = "variant", source = "variantLabel")
    @Mapping(target = "qty", source = "quantity")
    @Mapping(target = "unitExtra", source = "unitOptionsPrice")
    @Mapping(target = "estGrams", source = "estimatedGrams")
    @Mapping(target = "finalTotal", source = "finalLineTotal")
    @Mapping(target = "substitution", expression = "java(v.getSubstitutionPreference() == null ? null : v.getSubstitutionPreference().dbValue())")
    @Mapping(target = "outcome", expression = "java(v.getOutcome() == null || v.getOutcome() == com.dailymarket.order.domain.ItemOutcome.PENDING ? null : v.getOutcome().apiValue())")
    @Mapping(target = "weighed", expression = "java(Boolean.TRUE.equals(v.getWeighed()))")
    @Mapping(target = "reviewed", expression = "java(Boolean.TRUE.equals(v.getReviewed()))")
    OrderItemView toItem(OrderItemDetailView v);

    List<OrderItemView> toItems(List<OrderItemDetailView> v);

    @Mapping(target = "text", source = "body")
    @Mapping(target = "by", source = "staffName")
    @Mapping(target = "at", source = "createdAt")
    NoteView toNote(OrderNote n);

    @Mapping(target = "status", expression = "java(h.getToStatus().dbValue())")
    @Mapping(target = "at", source = "createdAt")
    @Mapping(target = "by", expression = "java(h.getActorType().dbValue())")
    HistoryView toHistory(OrderStatusHistory h);

    @Mapping(target = "at", source = "createdAt")
    @Mapping(target = "by", source = "staffName")
    @Mapping(target = "charged", source = "chargedFromHold")
    AdjustmentView toAdjustment(OrderAdjustment a);

    default List<String> addons(String[] values) {
        return values == null ? List.of() : Arrays.asList(values);
    }
}
