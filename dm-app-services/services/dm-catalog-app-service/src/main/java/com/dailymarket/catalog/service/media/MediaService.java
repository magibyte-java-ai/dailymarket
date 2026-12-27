package com.dailymarket.catalog.service.media;

import com.dailymarket.catalog.config.MediaProperties;
import com.dailymarket.catalog.domain.MediaAsset;
import com.dailymarket.catalog.dto.MediaUploadResponse;
import com.dailymarket.catalog.repository.MediaAssetRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** admin.media.upload: validates the image, stores the bytes in {@link MediaStorage} and the metadata in media_assets. */
@Service
public class MediaService {

    static final Set<String> PURPOSES = Set.of("product", "banner", "category");

    private final MediaStorage storage;
    private final MediaAssetRepository assets;
    private final MediaProperties props;
    private final AdminAudit audit;

    public MediaService(MediaStorage storage, MediaAssetRepository assets, MediaProperties props, AdminAudit audit) {
        this.storage = storage;
        this.assets = assets;
        this.props = props;
        this.audit = audit;
    }

    @Transactional
    public MediaUploadResponse upload(MultipartFile file, String purpose, CurrentUser user) {
        String use = purpose == null || purpose.isBlank() ? "product" : purpose.trim().toLowerCase(Locale.ROOT);
        if (!PURPOSES.contains(use)) throw ApiException.validation("for", "Upload for one of: product, banner, category.");
        if (file == null || file.isEmpty()) throw ApiException.validation("file", "Choose an image to upload.");
        if (file.getSize() > props.maxSize().toBytes()) {
            String msg = "Images can be up to " + props.maxSize().toMegabytes() + " MB.";
            // the frontend mock answers 413 FILE_TOO_LARGE; the platform has no 413 code, so: 400 with that reason
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "FILE_TOO_LARGE", msg, Map.of("file", msg));
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw ApiException.validation("file", "The upload was interrupted. Please try again.");
        }
        String type = sniff(bytes);
        if (type == null || !MediaProperties.CONTENT_TYPES.contains(type)) {
            String name = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank() ? "This file" : file.getOriginalFilename();
            throw ApiException.validation("file", name + " isn't a JPG, PNG or WebP image.");
        }
        int[] size = dimensions(bytes, type);
        if (size == null || size[0] <= 0 || size[1] <= 0) throw ApiException.validation("file", "This image can't be read.");

        String key = use + "s/" + UUID.randomUUID() + extension(type);
        storage.put(key, bytes, type);
        try {
            MediaAsset a = new MediaAsset();
            a.setPurpose(use);
            a.setStorageKey(key);
            a.setContentType(type);
            a.setWidthPx(size[0]);
            a.setHeightPx(size[1]);
            a.setSizeBytes(bytes.length);
            a.setUploadedByStaffId(user.userId());
            MediaAsset saved = assets.saveAndFlush(a);
            audit.record("media.upload", "media", saved.apiId(), "Uploaded a " + use + " photo",
                    Map.of("key", key, "bytes", bytes.length));
            return new MediaUploadResponse(saved.apiId(), props.url(key), size[0], size[1], bytes.length, type);
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
    }

    /** The real type from the file's magic bytes (the client's Content-Type is not trusted). */
    static String sniff(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }

    static int[] dimensions(byte[] bytes, String type) {
        if ("image/webp".equals(type)) return webpDimensions(bytes);
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            return img == null ? null : new int[] {img.getWidth(), img.getHeight()};
        } catch (IOException e) {
            return null;
        }
    }

    /** WebP header parsing (VP8, VP8L, VP8X); the JDK has no WebP reader. */
    static int[] webpDimensions(byte[] b) {
        if (b.length < 30) return null;
        String chunk = new String(b, 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
        switch (chunk) {
            case "VP8 " -> {
                int w = ((b[26] & 0xFF) | (b[27] & 0xFF) << 8) & 0x3FFF;
                int h = ((b[28] & 0xFF) | (b[29] & 0xFF) << 8) & 0x3FFF;
                return new int[] {w, h};
            }
            case "VP8L" -> {
                int bits = (b[21] & 0xFF) | (b[22] & 0xFF) << 8 | (b[23] & 0xFF) << 16 | (b[24] & 0xFF) << 24;
                return new int[] {(bits & 0x3FFF) + 1, ((bits >> 14) & 0x3FFF) + 1};
            }
            case "VP8X" -> {
                int w = 1 + ((b[24] & 0xFF) | (b[25] & 0xFF) << 8 | (b[26] & 0xFF) << 16);
                int h = 1 + ((b[27] & 0xFF) | (b[28] & 0xFF) << 8 | (b[29] & 0xFF) << 16);
                return new int[] {w, h};
            }
            default -> {
                return null;
            }
        }
    }

    private static String extension(String type) {
        return switch (type) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            default -> ".webp";
        };
    }
}
