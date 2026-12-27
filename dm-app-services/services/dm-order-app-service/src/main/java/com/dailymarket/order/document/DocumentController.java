package com.dailymarket.order.document;

import java.util.Optional;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves locally stored documents behind signed, expiring links (local storage only; with S3 the links point at S3).
 * Public path: the signature is the authorisation. 404 for anything wrong, so links can't be probed.
 */
@RestController
public class DocumentController {

    private final DocumentStorage storage;

    public DocumentController(DocumentStorage storage) {
        this.storage = storage;
    }

    @GetMapping("/documents/{folder}/{file:.+}")
    public ResponseEntity<byte[]> get(@PathVariable String folder, @PathVariable String file,
                                      @RequestParam(defaultValue = "0") long expires, @RequestParam(required = false) String sig) {
        Optional<byte[]> pdf = storage instanceof LocalDocumentStorage local ? local.read(folder + "/" + file, expires, sig) : Optional.empty();
        return pdf.map(bytes -> ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_PDF)
                        .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + file + "\"")
                        .cacheControl(CacheControl.noStore())
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
