package com.dailymarket.order.controller;

import com.dailymarket.order.dto.AdminDtos.Dashboard;
import com.dailymarket.order.dto.AdminDtos.SalesReport;
import com.dailymarket.order.service.AdminOrderService;
import com.dailymarket.order.service.ReportService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** admin.dashboard, admin.reports.sales and admin.reports.export (CSV download). Permission: reports. */
@RestController
@RequiredArgsConstructor
@PreAuthorize(Roles.IS_ADMIN)
public class AdminReportController {

    private final ReportService reports;

    @GetMapping("/admin/dashboard")
    public ApiResponse<Dashboard> dashboard() {
        return ApiResponse.of(reports.dashboard());
    }

    @GetMapping("/admin/reports/sales")
    public ApiResponse<SalesReport> sales(@RequestParam(defaultValue = "30") String days, CurrentUser user) {
        AdminOrderService.require(user, ReportService.PERMISSION);
        return ApiResponse.of(reports.sales(ReportService.days(days)));
    }

    /** {@code dailymarket-{type}-last-{days}-days.csv}, UTF-8 with a BOM so Excel reads Chinese / Malay names. */
    @GetMapping("/admin/reports/{type}/export")
    public ResponseEntity<byte[]> export(@PathVariable String type, @RequestParam(defaultValue = "30") String days, CurrentUser user) {
        AdminOrderService.require(user, ReportService.PERMISSION);
        ReportService.requireType(type);
        int d = ReportService.days(days);
        String csv = reports.export(type, d);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv;charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"dailymarket-" + type + "-last-" + d + "-days.csv\"")
                .body(("\uFEFF" + csv).getBytes(StandardCharsets.UTF_8));
    }
}