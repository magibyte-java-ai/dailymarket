package com.dailymarket.delivery.dto;

/** { slot: "Morning (9 am – 1 pm)", state: "available" | "full" }. */
public record SlotView(String slot, String state) {}