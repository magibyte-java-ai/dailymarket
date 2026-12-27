package com.dailymarket.order.controller;

import com.dailymarket.order.dto.OrderDtos.CancelRequest;
import com.dailymarket.order.dto.OrderDtos.CancelResponse;
import com.dailymarket.order.dto.OrderDtos.DocumentLink;
import com.dailymarket.order.dto.OrderDtos.OrderSummaryDto;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.dto.OrderDtos.ReorderResponse;
import com.dailymarket.order.service.OrderService;
import com.dailymarket.order.service.OrderService.MinePage;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.PageQuery;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Customer endpoints: orders.mine/get/reorder/cancel/receipt. Someone else's order is 404. */
@RestController
@RequiredArgsConstructor
@PreAuthorize(Roles.IS_CUSTOMER)
public class OrderController {

    private final OrderService orders;

    /** {@code { data, meta: { page, pageSize, total, counts: { all, unpaid, processing, shipping, delivered, canceled } } }}. */
    public record MineResponse(List<OrderSummaryDto> data, MineMeta meta) {}

    public record MineMeta(int page, int pageSize, long total, Map<String, Long> counts) {}

    @GetMapping("/me/orders")
    public MineResponse mine(CurrentUser user, @RequestParam(required = false) String status,
                             @RequestParam(required = false) Integer page,
                             @RequestParam(required = false) Integer pageSize) {
        MinePage p = orders.mine(user, status, new PageQuery(page, pageSize, null));
        return new MineResponse(p.page().getContent(),
                new MineMeta(p.page().getNumber() + 1, p.page().getSize(), p.page().getTotalElements(), p.counts()));
    }

    @GetMapping("/orders/{id}")
    public ApiResponse<OrderView> get(CurrentUser user, @PathVariable String id) {
        return ApiResponse.of(orders.get(user, id));
    }

    @PostMapping("/orders/{id}/cancel")
    public ApiResponse<CancelResponse> cancel(CurrentUser user, @PathVariable String id, @Valid @RequestBody CancelRequest body) {
        return ApiResponse.of(orders.cancel(user, id, body.reason(), body.note()));
    }

    @PostMapping("/orders/{id}/reorder")
    public ApiResponse<ReorderResponse> reorder(CurrentUser user, @PathVariable String id) {
        return ApiResponse.of(orders.reorder(user, id));
    }

    /** Always a PDF ({@code ?format=html} from the storefront is accepted; browsers open the PDF the same way). */
    @GetMapping("/orders/{id}/receipt")
    public ApiResponse<DocumentLink> receipt(CurrentUser user, @PathVariable String id,
                                             @RequestParam(required = false) String format) {
        return ApiResponse.of(orders.receipt(user, id));
    }
}