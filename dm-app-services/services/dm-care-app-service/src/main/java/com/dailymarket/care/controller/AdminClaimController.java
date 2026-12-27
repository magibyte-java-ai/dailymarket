package com.dailymarket.care.controller;

import com.dailymarket.care.dto.CareDtos.ClaimPage;
import com.dailymarket.care.dto.CareDtos.ResolveRequest;
import com.dailymarket.care.dto.CareDtos.ResolveResult;
import com.dailymarket.care.service.AdminClaimService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.PageQuery;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** admin.claims.*: staff with the "orders" permission (the admin page's Guard perm="orders"), or "*". */
@RestController
@PreAuthorize(AdminClaimController.CAN_MANAGE)
public class AdminClaimController {

    static final String CAN_MANAGE = "hasRole('ADMIN') and (hasAuthority('orders') or hasAuthority('*'))";

    private final AdminClaimService admin;

    public AdminClaimController(AdminClaimService admin) {
        this.admin = admin;
    }

    @GetMapping("/admin/claims")
    public ClaimPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String q,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                          @ModelAttribute PageQuery page) {
        return admin.list(status, q, from, to, page);
    }

    @PatchMapping("/admin/claims/{id}")
    public ApiResponse<ResolveResult> resolve(@PathVariable String id, @Valid @RequestBody ResolveRequest body, CurrentUser user) {
        return ApiResponse.of(admin.resolve(id, body, user));
    }
}