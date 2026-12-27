package com.dailymarket.catalog.controller;

import com.dailymarket.catalog.dto.OptionLibraryGroup;
import com.dailymarket.catalog.dto.OptionsSaveRequest;
import com.dailymarket.catalog.service.OptionLibraryService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** admin.options.get / admin.options.save */
@RestController
@RequestMapping("/admin/product-options")
@PreAuthorize(Permissions.CAN_CATALOG)
public class AdminOptionController {

    private final OptionLibraryService options;

    public AdminOptionController(OptionLibraryService options) {
        this.options = options;
    }

    @GetMapping
    public ApiResponse<List<OptionLibraryGroup>> get() {
        return ApiResponse.of(options.get());
    }

    @PutMapping
    public ApiResponse<List<OptionLibraryGroup>> save(@Valid @RequestBody OptionsSaveRequest body) {
        return ApiResponse.of(options.save(body));
    }
}