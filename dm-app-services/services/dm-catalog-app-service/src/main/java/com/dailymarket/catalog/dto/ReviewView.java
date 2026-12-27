package com.dailymarket.catalog.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** dm-review-app-service GET /internal/products/{productId}/reviews item (same as GET /products/:id/reviews). */
public record ReviewView(String id, String author, Integer rating, String title, String text, List<String> photos,
                         OffsetDateTime date, Boolean verified, Integer helpful) {}