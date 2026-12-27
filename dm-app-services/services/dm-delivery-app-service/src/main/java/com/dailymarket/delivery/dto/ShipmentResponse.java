package com.dailymarket.delivery.dto;

/** { id: "DM-510231", status, tracking }. */
public record ShipmentResponse(String id, String status, TrackingInfo.Tracking tracking) {}