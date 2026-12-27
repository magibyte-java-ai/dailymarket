package com.dailymarket.care.service;

import com.dailymarket.care.exception.FileTooLargeException;
import com.dailymarket.platform.error.ApiException;
import java.util.Set;

/**
 * Stores an uploaded image and returns its public URL. Implementations: {@link LocalPhotoStorage} (MEDIA_STORAGE=local,
 * the default, for dev) and {@link S3PhotoStorage} (MEDIA_STORAGE=s3).
 */
public interface PhotoStorage {

    Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    String store(String folder, String fileName, String contentType, byte[] bytes);

    /** Every adapter re-checks what it is asked to store: an image type we serve, not empty, not over the limit. */
    static void check(String contentType, byte[] bytes, long maxBytes) {
        if (contentType == null || !CONTENT_TYPES.contains(contentType)) {
            throw ApiException.validation("file", "Photos must be images (JPG, PNG or WebP)");
        }
        if (bytes == null || bytes.length == 0) throw ApiException.validation("file", "Choose a photo to upload");
        if (bytes.length > maxBytes) throw new FileTooLargeException();
    }

    /** Folder and file names become object keys / paths: letters, digits, dot, dash and underscore only. */
    static void checkName(String folder, String fileName) {
        if (folder == null || !folder.matches("[a-z0-9_-]{1,40}") || fileName == null || !fileName.matches("[A-Za-z0-9_-]{1,80}\\.[a-z]{2,5}")) {
            throw new IllegalArgumentException("Unsafe media path: " + folder + "/" + fileName);
        }
    }
}
