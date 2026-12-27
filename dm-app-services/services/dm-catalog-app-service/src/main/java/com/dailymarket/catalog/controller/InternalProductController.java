package com.dailymarket.catalog.controller;

import com.dailymarket.catalog.config.Lang;
import com.dailymarket.catalog.dto.ByIdsRequest;
import com.dailymarket.catalog.dto.ProductSnapshot;
import com.dailymarket.catalog.dto.SnapshotRequest;
import com.dailymarket.catalog.service.ProductReadService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service product snapshots (CONVENTIONS §4). Unknown slugs/ids are omitted. */
@RestController
@RequestMapping("/internal/products")
public class InternalProductController {

    private final ProductReadService read;

    public InternalProductController(ProductReadService read) {
        this.read = read;
    }

    @PostMapping("/snapshot")
    public ApiResponse<List<ProductSnapshot>> snapshot(
            @Valid @RequestBody SnapshotRequest body,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage) {
        return ApiResponse.of(read.snapshotsBySlugs(body.slugs(), Lang.resolve(acceptLanguage)));
    }

    @PostMapping("/by-ids")
    public ApiResponse<List<ProductSnapshot>> byIds(
            @Valid @RequestBody ByIdsRequest body,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage) {
        return ApiResponse.of(read.snapshots(body.ids(), Lang.resolve(acceptLanguage)));
    }
}