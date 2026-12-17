package com.puneetjeswani.razorpay.payment_service.controller;

import com.puneetjeswani.razorpay.common_lib.context.MerchantContext;
import com.puneetjeswani.razorpay.payment_service.dto.request.PaymentInitRequest;
import com.puneetjeswani.razorpay.payment_service.dto.response.PaymentResponse;
import com.puneetjeswani.razorpay.payment_service.dto.response.RefundResponse;
import com.puneetjeswani.razorpay.payment_service.service.PaymentService;
import com.puneetjeswani.razorpay.payment_service.service.RefundService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RequestMapping("/v1/payments")
@RestController
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final RefundService refundService;
    private final MerchantContext merchantContext;

    @PostMapping
    public ResponseEntity<PaymentResponse> initiate(@Valid @RequestBody PaymentInitRequest request,
                                                    @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.initiate(merchantContext.getMerchantId(), request, idempotencyKey));
    }

    @PostMapping("/{paymentId}/capture")
    public ResponseEntity<PaymentResponse> capture(@PathVariable UUID paymentId) {
        return ResponseEntity.ok(paymentService.capture(merchantContext.getMerchantId(), paymentId));
    }

    @PostMapping("/{paymentId}/refund")
    public ResponseEntity<RefundResponse> refund(@PathVariable UUID paymentId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(refundService.refund(merchantContext.getMerchantId(), paymentId));
    }

}
