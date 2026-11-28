package com.puneetjeswani.razorpay.payment_service.gateway;


import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentRequest;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentResult;

import java.util.UUID;

public interface PaymentAdapter {

    PaymentResult initiate(PaymentRequest request);

    PaymentResult capture(UUID paymentId);
}
