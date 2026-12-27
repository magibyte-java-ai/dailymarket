package com.dailymarket.order.controller;

import com.dailymarket.order.dto.AdminDtos.AdjustRequest;
import com.dailymarket.order.dto.AdminDtos.AdjustResponse;
import com.dailymarket.order.dto.AdminDtos.AdminOrderRow;
import com.dailymarket.order.dto.AdminDtos.BulkStatusRequest;
import com.dailymarket.order.dto.AdminDtos.EinvoiceActionRequest;
import com.dailymarket.order.dto.AdminDtos.NoteRequest;
import com.dailymarket.order.dto.AdminDtos.OrderListFilter;
import com.dailymarket.order.dto.AdminDtos.StatusResponse;
import com.dailymarket.order.dto.AdminDtos.UpdateStatusRequest;
import com.dailymarket.order.dto.OrderDtos.DocumentLink;
import com.dailymarket.order.dto.OrderDtos.EinvoiceView;
import com.dailymarket.order.dto.OrderDtos.NoteView;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.service.AdminOrderService;
import com.dailymarket.order.service.AdminOrderService.RowsPage;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.BulkResult;
import com.dailymarket.platform.web.PageQuery;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Staff: admin.orders.* (except refund → dm-payment-app-service, driver / shipment → dm-delivery-app-service). Permission: orders. */
@RestController
@RequestMapping("/admin/orders")
@RequiredArgsConstructor
@PreAuthorize(Roles.IS_ADMIN)
public class AdminOrderController {

    private final AdminOrderService admin;

    /** ?q=&stage=&status=&payment=&method=&from=&to=&sort=lagging(default)|newest|oldest|total-desc|field,dir&page=&pageSize= */
    @GetMapping
    public ApiResponse<List<AdminOrderRow>> list(CurrentUser user,
                                                 @RequestParam(required = false) String q,
                                                 @RequestParam(required = false) String stage,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String payment,
                                                 @RequestParam(required = false) String method,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                 @RequestParam(required = false) String sort,
                                                 @RequestParam(required = false) Integer page,
                                                 @RequestParam(required = false) Integer pageSize) {
        AdminOrderService.require(user, AdminOrderService.PERMISSION);
        RowsPage r = admin.list(new OrderListFilter(q, stage, status, payment, method, from, to), new PageQuery(page, pageSize, sort));
        return ApiResponse.list(r.rows(), r.page(), r.pageSize(), r.total());
    }

    @PostMapping("/bulk-status")
    public ApiResponse<BulkResult> bulkStatus(@Valid @RequestBody BulkStatusRequest body, CurrentUser user) {
        AdminOrderService.require(user, AdminOrderService.PERMISSION);
        return ApiResponse.of(admin.bulkStatus(body, user));
    }

    @GetMapping("/{id}")
    public ApiResponse<OrderView> get(@PathVariable String id, CurrentUser user) {
        AdminOrderService.require(user, AdminOrderService.PERMISSION);
        return ApiResponse.of(admin.get(id));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<StatusResponse> updateStatus(@PathVariable String id, @Valid @RequestBody UpdateStatusRequest body, CurrentUser user) {
        AdminOrderService.require(user, AdminOrderService.PERMISSION);
        return ApiResponse.of(admin.updateStatus(id, body, user));
    }

    @PostMapping("/{id}/adjustments")
    public ApiResponse<AdjustResponse> adjust(@PathVariable String id, @Valid @RequestBody AdjustRequest body, CurrentUser user) {
        AdminOrderService.require(user, AdminOrderService.PERMISSION);
        return ApiResponse.of(admin.adjust(id, body, user));
    }

    @PostMapping("/{id}/notes")
    public ResponseEntity<ApiResponse<NoteView>> note(@PathVariable String id, @Valid @RequestBody NoteRequest body, CurrentUser user) {
        AdminOrderService.require(user, AdminOrderService.PERMISSION);
        return ResponseEntity.created(URI.create("/admin/orders/" + id + "/notes")).body(ApiResponse.of(admin.note(id, body.text(), user)));
    }

    @PostMapping("/{id}/einvoice")
    public ApiResponse<EinvoiceView> einvoice(@PathVariable String id, @Valid @RequestBody EinvoiceActionRequest body, CurrentUser user) {
        AdminOrderService.require(user, AdminOrderService.PERMISSION);
        return ApiResponse.of(admin.einvoice(id, body, user));
    }

    @GetMapping("/{id}/packing-slip")
    public ApiResponse<DocumentLink> packingSlip(@PathVariable String id, CurrentUser user) {
        AdminOrderService.require(user, AdminOrderService.PERMISSION);
        return ApiResponse.of(admin.packingSlip(id));
    }
}