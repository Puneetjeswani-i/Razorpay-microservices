package com.puneetjeswani.razorpay.merchant_service.dto.request;


import com.puneetjeswani.razorpay.common_lib.enums.Environment;
import jakarta.validation.constraints.NotNull;

public record CreateApiKeyRequest(
        @NotNull(message = "Environment is required")
        Environment environment
) {
}
