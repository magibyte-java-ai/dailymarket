package com.dailymarket.content.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** admin.faq.save result: how many questions were saved, when, and the saved list (with translations). */
public record FaqSaveResult(int count, OffsetDateTime updatedAt, List<FaqView> items) {}
