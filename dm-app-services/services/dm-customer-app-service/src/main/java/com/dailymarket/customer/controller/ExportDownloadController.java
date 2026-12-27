package com.dailymarket.customer.controller;

import com.dailymarket.customer.service.export.ExportStorage;
import com.dailymarket.customer.service.export.LocalExportStorage;
import com.dailymarket.platform.error.ApiException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Download of a PDPA export kept on local disk (EXPORT_STORAGE=local): the signed, expiring link put in
 * {@code GET /me/export}'s url. Public path (the signature is the credential, like an S3 presigned URL); with S3
 * storage the url points at S3 and this endpoint answers 404.
 */
@RestController
public class ExportDownloadController {

    private final ExportStorage storage;

    public ExportDownloadController(ExportStorage storage) {
        this.storage = storage;
    }

    @GetMapping("/me/export/download")
    public ResponseEntity<Resource> download(@RequestParam String key, @RequestParam long exp, @RequestParam String sig) {
        if (!(storage instanceof LocalExportStorage local)) throw ApiException.notFound("export", key);
        var file = local.open(key, exp, sig).orElseThrow(() -> ApiException.notFound("export", key));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("dailymarket-data-export.json").build().toString())
                .body(new FileSystemResource(file));
    }
}
