package com.dailymarket.review.service;

import java.util.Set;

/** Stores an uploaded image and returns its public URL. Implementations: LocalPhotoStorage (dev), S3PhotoStorage. */
public interface PhotoStorage {

    Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    String store(String folder, String fileName, String contentType, byte[] bytes);

    /** Last line of defence: PhotoService already checks the bytes; adapters refuse anything else. */
    static void check(String folder, String fileName, String contentType, byte[] bytes, long maxBytes) {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Empty photo");
        if (bytes.length > maxBytes) throw new IllegalArgumentException("Photo larger than " + maxBytes + " bytes");
        if (contentType == null || !CONTENT_TYPES.contains(contentType)) throw new IllegalArgumentException("Unsupported content type " + contentType);
        if (!safe(folder) || !safe(fileName)) throw new IllegalArgumentException("Unsafe storage path");
    }

    private static boolean safe(String part) {
        return part != null && part.matches("[A-Za-z0-9_.-]{1,100}") && !part.contains("..");
    }
}
