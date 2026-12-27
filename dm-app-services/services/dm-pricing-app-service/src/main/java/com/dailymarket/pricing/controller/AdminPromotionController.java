package com.dailymarket.pricing.controller;

import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.pricing.dto.AdminPromotionView;
import com.dailymarket.pricing.dto.PromotionSaveRequest;
import com.dailymarket.pricing.service.PromotionService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** admin.promotions.list / save / delete (staff permission {@code marketing}). */
@RestController
@RequestMapping("/admin/promotions")
@PreAuthorize(Roles.IS_ADMIN)
public class AdminPromotionController {

    private final PromotionService promotions;

    public AdminPromotionController(PromotionService promotions) {
        this.promotions = promotions;
    }

    /** Every promotion, newest first (not paged, like the prototype). Optional filters: ?q&state=live|scheduled|ended|off&type. */
    @GetMapping
    public ApiResponse<List<AdminPromotionView>> list(CurrentUser user, @RequestParam(required = false) String q,
                                                      @RequestParam(required = false) String state,
                                                      @RequestParam(required = false) String type) {
        Permissions.require(user, Permissions.MARKETING);
        return ApiResponse.of(promotions.adminList(q, state, type));
    }

    /** PUT /admin/promotions/new creates (201); PUT /admin/promotions/{slug} updates (200, 404 if unknown). */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<AdminPromotionView>> save(CurrentUser user, @PathVariable String id,
                                                                @Valid @RequestBody PromotionSaveRequest body) {
        Permissions.require(user, Permissions.MARKETING);
        PromotionService.Saved saved = promotions.save(id, body);
        if (saved.created()) {
            return ResponseEntity.created(URI.create("/admin/promotions/" + saved.promotion().id())).body(ApiResponse.of(saved.promotion()));
        }
        return ResponseEntity.ok(ApiResponse.of(saved.promotion()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(CurrentUser user, @PathVariable String id) {
        Permissions.require(user, Permissions.MARKETING);
        promotions.delete(id);
        return ResponseEntity.noContent().build();
    }
}
