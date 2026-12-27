package com.dailymarket.catalog.dto;

/** admin.media.upload */
public record MediaUploadResponse(String id, String url, int width, int height, int size, String contentType) {}