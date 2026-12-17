package com.puneetjeswani.razorpay.payment_service.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.enums.RefundStatus;

import java.time.LocalDateTime;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RefundResponse(
        UUID id,
        UUID paymentId,
        Money amount,
        RefundStatus status,
        String errorCode,
        String errorDescription,
        LocalDateTime processedAt
) {
}
