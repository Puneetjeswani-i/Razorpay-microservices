package com.puneetjeswani.razorpay.payment_service.gateway;


import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentRequest;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentResult;

import com.puneetjeswani.razorpay.common_lib.entity.Money;

import java.util.UUID;

public interface PaymentAdapter {

    PaymentResult initiate(PaymentRequest request);

    PaymentResult capture(UUID paymentId);

    // Returns Success or Failure. Pending is not supported: there is no refund callback.
    PaymentResult refund(UUID paymentId, Money amount);
}
