package com.puneetjeswani.razorpay.merchant_service.dto.request;


import com.puneetjeswani.razorpay.common_lib.enums.Environment;

public record CreateApiKeyRequest(
        Environment environment
) {
}
