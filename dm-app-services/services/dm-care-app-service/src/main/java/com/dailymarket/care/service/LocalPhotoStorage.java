package com.dailymarket.care.service;

import com.dailymarket.care.config.StorageProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Development storage (MEDIA_STORAGE=local, the default): files under dm.storage.local-dir, URLs under
 * dm.storage.public-base-url. LocalMediaConfiguration serves them at GET /media/** so dev URLs work.
 */
@Component
@ConditionalOnProperty(name = "dm.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalPhotoStorage implements PhotoStorage {

    private final Path root;
    private final String baseUrl;
    private final long maxBytes;

    public LocalPhotoStorage(StorageProperties props) {
        this.root = Path.of(props.localDir() == null || props.localDir().isBlank()
                ? System.getProperty("java.io.tmpdir") + "/dm-media" : props.localDir()).toAbsolutePath().normalize();
        String base = props.publicBaseUrl() == null || props.publicBaseUrl().isBlank() ? "http://localhost:8093/media" : props.publicBaseUrl();
        this.baseUrl = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        this.maxBytes = props.maxBytesOrDefault();
    }

    @Override
    public String store(String folder, String fileName, String contentType, byte[] bytes) {
        PhotoStorage.checkName(folder, fileName);
        PhotoStorage.check(contentType, bytes, maxBytes);
        try {
            Path dir = root.resolve(folder);
            Files.createDirectories(dir);
            Files.write(dir.resolve(fileName), bytes);
            return baseUrl + "/" + folder + "/" + fileName;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The folder served at GET /media/** (see LocalMediaConfiguration), as a file: URL ending in "/". */
    public String location() {
        String location = root.toUri().toString();
        return location.endsWith("/") ? location : location + "/";
    }
}
