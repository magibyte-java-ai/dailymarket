package com.dailymarket.inventory.controller;

import com.dailymarket.inventory.dto.InventoryDtos.InventoryPage;
import com.dailymarket.inventory.dto.InventoryDtos.InventoryUpdateRequest;
import com.dailymarket.inventory.dto.InventoryDtos.InventoryUpdateResult;
import com.dailymarket.inventory.service.AdminInventoryService;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.PageQuery;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** admin.inventory.list / admin.inventory.update (staff permission {@code catalog}). */
@RestController
@RequestMapping("/admin/inventory")
@PreAuthorize(Roles.IS_ADMIN)
public class AdminInventoryController {

    static final String PERMISSION = "catalog";

    private final AdminInventoryService inventory;

    public AdminInventoryController(AdminInventoryService inventory) {
        this.inventory = inventory;
    }

    /**
     * ?page&pageSize&sort=stock|name|waiting|productId[,desc]&show=low|out|waiting&q&category&lowThreshold.
     * Envelope: { data, meta { page, pageSize, total, lowThreshold, counts { products, low, out, waiting } } }.
     */
    @GetMapping
    public InventoryPage list(CurrentUser user, PageQuery page, @RequestParam(required = false) String show,
                              @RequestParam(required = false) String q, @RequestParam(required = false) String category,
                              @RequestParam(required = false) Integer lowThreshold) {
        requireCatalog(user);
        return inventory.list(page, show, q, category, lowThreshold);
    }

    /** Body {variantId, stock, reason?}: "Set" and "+10" in the admin table. */
    @PatchMapping("/{productId}")
    public ApiResponse<InventoryUpdateResult> update(@PathVariable String productId, @Valid @RequestBody InventoryUpdateRequest body,
                                                     CurrentUser user) {
        requireCatalog(user);
        return ApiResponse.of(inventory.update(productId, body, user));
    }

    private static void requireCatalog(CurrentUser user) {
        if (!user.can(PERMISSION)) throw ApiException.forbidden("You don't have access to " + PERMISSION + ".");
    }
}
