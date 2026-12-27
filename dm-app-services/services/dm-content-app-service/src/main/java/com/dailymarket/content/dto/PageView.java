package com.dailymarket.content.dto;

import java.time.OffsetDateTime;

/** content.page / admin.content.save result. */
public record PageView(String slug, String title, String body, int version, String language, OffsetDateTime updatedAt) {}