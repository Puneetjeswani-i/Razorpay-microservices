package com.puneetjeswani.razorpay.payment_service.service;

import com.puneetjeswani.razorpay.payment_service.dto.response.RefundResponse;

import java.util.UUID;

public interface RefundService {

    RefundResponse refund(UUID merchantId, UUID paymentId);
}
