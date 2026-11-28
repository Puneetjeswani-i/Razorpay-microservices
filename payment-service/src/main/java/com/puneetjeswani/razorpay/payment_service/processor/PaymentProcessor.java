package com.puneetjeswani.razorpay.payment_service.processor;


import com.puneetjeswani.razorpay.common_lib.dto.PaymentProcessorRequest;
import com.puneetjeswani.razorpay.common_lib.dto.PaymentProcessorResponse;

public interface PaymentProcessor {

    PaymentProcessorResponse charge(PaymentProcessorRequest request);

}
