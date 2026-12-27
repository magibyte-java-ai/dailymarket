package com.dailymarket.catalog.dto;

import java.util.List;

/** catalog.suggestions. recent is always empty: it is per-shopper and kept on the client (responses are cached publicly). */
public record Suggestions(List<String> terms, List<String> recent, List<String> popular) {}