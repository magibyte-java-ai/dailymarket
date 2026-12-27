package com.dailymarket.payment.controller;

import com.dailymarket.payment.dto.PaymentDtos.RefundRecord;
import com.dailymarket.payment.dto.PaymentDtos.RefundRequest;
import com.dailymarket.payment.service.RefundService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/orders")
@PreAuthorize(Roles.IS_ADMIN)
public class AdminRefundController {

    private final RefundService refunds;

    public AdminRefundController(RefundService refunds) {
        this.refunds = refunds;
    }

    /** admin.orders.refund (send Idempotency-Key) */
    @PostMapping("/{id}/refunds")
    public ResponseEntity<ApiResponse<RefundRecord>> refund(@PathVariable("id") String orderNumber,
                                                            @Valid @RequestBody RefundRequest req, CurrentUser user) {
        RefundRecord r = refunds.adminRefund(orderNumber, req, user);
        return ResponseEntity.created(URI.create("/admin/orders/" + orderNumber + "/refunds/" + r.id())).body(ApiResponse.of(r));
    }
}
