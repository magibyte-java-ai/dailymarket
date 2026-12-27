package com.dailymarket.delivery.dto;

import java.time.LocalDate;
import java.util.List;

public record PickupStoresResponse(List<StoreView> stores, List<String> slots, List<LocalDate> dates) {

    public record StoreView(String id, String name, String address, String hours) {}
}