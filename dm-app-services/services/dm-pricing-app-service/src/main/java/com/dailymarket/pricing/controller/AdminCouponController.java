package com.dailymarket.pricing.controller;

import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.pricing.dto.AdminCouponView;
import com.dailymarket.pricing.dto.CouponSaveRequest;
import com.dailymarket.pricing.service.CouponService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** admin.coupons.list / save / delete (staff permission {@code marketing}). */
@RestController
@RequestMapping("/admin/coupons")
@PreAuthorize(Roles.IS_ADMIN)
public class AdminCouponController {

    private final CouponService coupons;

    public AdminCouponController(CouponService coupons) {
        this.coupons = coupons;
    }

    /** Every code (not paged, like the prototype). Optional filters: ?q&state=active|used-up|expired|upcoming|off&type. */
    @GetMapping
    public ApiResponse<List<AdminCouponView>> list(CurrentUser user, @RequestParam(required = false) String q,
                                                   @RequestParam(required = false) String state,
                                                   @RequestParam(required = false) String type) {
        Permissions.require(user, Permissions.MARKETING);
        return ApiResponse.of(coupons.adminList(q, state, type));
    }

    /** Create (body {@code isNew: true} or If-None-Match: *; 201, 409 CODE_TAKEN) or update (200, 404 if unknown). */
    @PutMapping("/{code}")
    public ResponseEntity<ApiResponse<AdminCouponView>> save(CurrentUser user, @PathVariable String code,
                                                             @Valid @RequestBody CouponSaveRequest body,
                                                             @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        Permissions.require(user, Permissions.MARKETING);
        CouponService.Saved saved = coupons.save(code, body, "*".equals(ifNoneMatch));
        if (saved.created()) {
            return ResponseEntity.created(URI.create("/admin/coupons/" + saved.coupon().code())).body(ApiResponse.of(saved.coupon()));
        }
        return ResponseEntity.ok(ApiResponse.of(saved.coupon()));
    }

    @DeleteMapping("/{code}")
    public ResponseEntity<Void> delete(CurrentUser user, @PathVariable String code) {
        Permissions.require(user, Permissions.MARKETING);
        coupons.delete(code);
        return ResponseEntity.noContent().build();
    }
}
