package com.dailymarket.catalog.controller;

import com.dailymarket.catalog.dto.MediaUploadResponse;
import com.dailymarket.catalog.service.media.MediaService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import java.net.URI;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** admin.media.upload (multipart/form-data: file, for=product|banner|category). */
@RestController
@PreAuthorize(Permissions.CAN_UPLOAD)
public class AdminMediaController {

    private final MediaService media;

    public AdminMediaController(MediaService media) {
        this.media = media;
    }

    @PostMapping(path = "/admin/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<MediaUploadResponse>> upload(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "for", required = false) String purpose,
            CurrentUser user) {
        MediaUploadResponse saved = media.upload(file, purpose, user);
        return ResponseEntity.created(URI.create(saved.url())).body(ApiResponse.of(saved));
    }
}