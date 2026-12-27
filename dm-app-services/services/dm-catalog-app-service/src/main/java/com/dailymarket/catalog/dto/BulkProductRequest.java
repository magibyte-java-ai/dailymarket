package com.dailymarket.catalog.dto;

import java.util.List;

/**
 * POST /admin/products/bulk: {"action":"status","status":"archived","ids":["a","b"]} or {"action":"delete","ids":[…]}.
 * Checked in ProductAdminService so the messages match the admin ("Select at least one product.", "Unknown status.").
 */
public record BulkProductRequest(String action, String status, List<String> ids) {}