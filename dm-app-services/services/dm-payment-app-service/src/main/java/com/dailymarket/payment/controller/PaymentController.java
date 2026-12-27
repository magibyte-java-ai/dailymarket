package com.dailymarket.payment.controller;

import com.dailymarket.payment.dto.PaymentDtos.PaymentMethodsResponse;
import com.dailymarket.payment.dto.PaymentDtos.PaymentResultRequest;
import com.dailymarket.payment.dto.PaymentDtos.PaymentResultResponse;
import com.dailymarket.payment.dto.PaymentDtos.StartPaymentRequest;
import com.dailymarket.payment.dto.PaymentDtos.StartPaymentResponse;
import com.dailymarket.payment.service.PaymentService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.net.URI;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Shopper endpoints (guest or customer): payments.methods, payments.start, payments.update, plus iPay88's
 * ResponseURL (browser POST → 303 to the storefront's /payment/return) and BackendURL (server POST → "RECEIVEOK").
 */
@RestController
public class PaymentController {

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    /** payments.methods ?total=&fulfilment=delivery|pickup */
    @GetMapping("/payment-methods")
    public ApiResponse<PaymentMethodsResponse> methods(@RequestParam(required = false) BigDecimal total,
                                                       @RequestParam(required = false) String fulfilment, CurrentUser user) {
        return ApiResponse.of(payments.methods(total, fulfilment, user));
    }

    /** payments.start (send Idempotency-Key) */
    @PostMapping("/payments/ipay88")
    public ApiResponse<StartPaymentResponse> start(@Valid @RequestBody StartPaymentRequest req, CurrentUser user) {
        return ApiResponse.of(payments.start(req, user));
    }

    /** payments.update: the gateway result relayed by the storefront (signature and requery verified). */
    @PatchMapping("/orders/{id}/payment")
    public ApiResponse<PaymentResultResponse> update(@PathVariable("id") String orderNumber,
                                                     @Valid @RequestBody PaymentResultRequest req) {
        return ApiResponse.of(payments.result(orderNumber, req));
    }

    /** iPay88 ResponseURL (form POST from the shopper's browser). */
    @PostMapping(value = "/payments/ipay88/response", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> response(@RequestParam Map<String, String> form) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create(payments.storefrontReturn(form))).build();
    }

    /** iPay88 BackendURL (server-to-server form POST). Plain text "RECEIVEOK" when recorded. */
    @PostMapping(value = "/payments/ipay88/backend", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> backend(@RequestParam Map<String, String> form) {
        String answer = payments.backendPost(form);
        return answer == null ? ResponseEntity.badRequest().body("INVALID") : ResponseEntity.ok(answer);
    }
}