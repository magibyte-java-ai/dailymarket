package com.dailymarket.care.service;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.care.config.StorageProperties;
import com.dailymarket.care.dto.CareDtos.PhotoUpload;
import com.dailymarket.care.exception.FileTooLargeException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** claims.uploadPhoto: JPEG, PNG or WebP up to 5 MB (413 FILE_TOO_LARGE), checked by content (magic bytes), stored behind PhotoStorage. */
@Service
public class PhotoService {

    private final PhotoStorage storage;
    private final StorageProperties props;

    public PhotoService(PhotoStorage storage, StorageProperties props) {
        this.storage = storage;
        this.props = props;
    }

    public PhotoUpload upload(String folder, MultipartFile file) {
        if (file == null || file.isEmpty()) throw ApiException.validation("file", "Choose a photo to upload");
        if (file.getSize() > props.maxBytesOrDefault()) throw new FileTooLargeException();
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw ApiException.validation("file", "The photo couldn't be read");
        }
        String ext = imageType(bytes);
        if (ext == null) throw ApiException.validation("file", "Photos must be images (JPG, PNG or WebP)");
        Integer width = null;
        Integer height = null;
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));   // WebP isn't readable by ImageIO: no size
            if (img != null) {
                width = img.getWidth();
                height = img.getHeight();
            }
        } catch (IOException ignored) {
            // size is optional
        }
        String name = "tmp_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12) + "." + ext;
        return new PhotoUpload(storage.store(folder, name, "image/" + (ext.equals("jpg") ? "jpeg" : ext), bytes), width, height);
    }

    static String imageType(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "jpg";
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        return null;
    }
}