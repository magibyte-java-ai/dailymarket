package com.dailymarket.delivery.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Admin: move a shipment on (packed, out_for_delivery, ready_for_pickup, delivered, failed). */
public record ShipmentStatusRequest(
        @NotBlank String status,
        @Size(max = 500) String note,
        @Size(max = 500) String proofPhotoUrl) {}