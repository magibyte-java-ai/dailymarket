package com.dailymarket.delivery.dto;

/** GET /internal/customers/{customerId}/location → { postcode, zoneId, zoneName, label }. */
public record CustomerLocationResponse(String postcode, Long zoneId, String zoneName, String label) {}