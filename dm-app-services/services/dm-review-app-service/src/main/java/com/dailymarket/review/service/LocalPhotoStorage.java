package com.dailymarket.review.service;

import com.dailymarket.review.config.StorageProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Development storage: files under dm.storage.local-dir, URLs under dm.storage.public-base-url (served at /media/**). */
@Component
@ConditionalOnProperty(name = "dm.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalPhotoStorage implements PhotoStorage {

    private final Path root;
    private final String baseUrl;
    private final long maxBytes;

    public LocalPhotoStorage(StorageProperties props) {
        this.root = root(props);
        String base = props.publicBaseUrl() == null || props.publicBaseUrl().isBlank() ? "http://localhost:8092/media" : props.publicBaseUrl();
        this.baseUrl = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        this.maxBytes = props.maxBytesOrDefault();
    }

    public static Path root(StorageProperties props) {
        return Path.of(props.localDir() == null || props.localDir().isBlank() ? System.getProperty("java.io.tmpdir") + "/dm-media" : props.localDir())
                .toAbsolutePath().normalize();
    }

    @Override
    public String store(String folder, String fileName, String contentType, byte[] bytes) {
        PhotoStorage.check(folder, fileName, contentType, bytes, maxBytes);
        try {
            Path dir = root.resolve(folder).normalize();
            Files.createDirectories(dir);
            Files.write(dir.resolve(fileName), bytes);
            return baseUrl + "/" + folder + "/" + fileName;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
