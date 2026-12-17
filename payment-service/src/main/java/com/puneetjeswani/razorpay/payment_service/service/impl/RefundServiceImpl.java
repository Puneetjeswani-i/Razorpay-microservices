package com.puneetjeswani.razorpay.payment_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.enums.EventAggregateType;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentEvent;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.common_lib.enums.RefundStatus;
import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.common_lib.exception.ResourceNotFoundException;
import com.puneetjeswani.razorpay.payment_service.dto.response.RefundResponse;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.entity.Refund;
import com.puneetjeswani.razorpay.payment_service.gateway.PaymentGatewayRouter;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentResult;
import com.puneetjeswani.razorpay.payment_service.outbox.OutboxEventPublisher;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.repository.RefundRepository;
import com.puneetjeswani.razorpay.payment_service.service.RefundService;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentTransitionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class RefundServiceImpl implements RefundService {

    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final PaymentGatewayRouter paymentGatewayRouter;
    private final PaymentTransitionService paymentTransitionService;
    private final OutboxEventPublisher eventPublisher;

    // Refunds the full amount of a payment that has not been picked for settlement yet.
    @Override
    @Transactional
    public RefundResponse refund(UUID merchantId, UUID paymentId) {
        // Settlement locks the same row when it picks payments, so only one of the two can win.
        Payment payment = paymentRepository.findByIdAndMerchantIdForUpdate(paymentId, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", paymentId));

        checkRefundable(payment);

        Refund refund = Refund.builder()
                .payment(payment)
                .merchantId(merchantId)
                .amount(payment.getAmount())
                .status(RefundStatus.PENDING)
                .build();

        PaymentResult result = paymentGatewayRouter.refund(payment.getMethod(), paymentId, payment.getAmount());

        switch (result) {
            case PaymentResult.Success success -> {
                LocalDateTime now = LocalDateTime.now();
                refund.setStatus(RefundStatus.PROCESSED);
                refund.setBankReference(success.bankReference());
                refund.setProcessedAt(now);
                paymentTransitionService.apply(payment, PaymentEvent.REFUND_COMPLETE);
                payment.setRefundedAt(now);
                paymentRepository.save(payment);
                log.info("Payment refunded, paymentId: {}", paymentId);
            }
            case PaymentResult.Failure failure -> {
                // The payment stays CAPTURED, so the merchant can try the refund again.
                refund.setStatus(RefundStatus.FAILED);
                refund.setErrorCode(failure.errorCode());
                refund.setErrorDescription(failure.errorDescription());
                log.warn("Refund failed, paymentId: {}, errorCode: {}", paymentId, failure.errorCode());
            }
            case PaymentResult.Pending ignored ->
                    throw new IllegalStateException("Pending refunds are not supported, paymentId: " + paymentId);
        }

        refund = refundRepository.save(refund);
        publishEvents(payment, refund);

        return new RefundResponse(refund.getId(), paymentId, refund.getAmount(), refund.getStatus(),
                refund.getErrorCode(), refund.getErrorDescription(), refund.getProcessedAt());
    }

    private static void checkRefundable(Payment payment) {
        if (payment.getStatus() == PaymentStatus.REFUNDED) {
            throw new BusinessRuleViolationException("PAYMENT_ALREADY_REFUNDED", "Payment is already refunded");
        }
        if (payment.getStatus() == PaymentStatus.SETTLED || payment.getSettlementStartedAt() != null) {
            throw new BusinessRuleViolationException("PAYMENT_SETTLEMENT_STARTED",
                    "Payment cannot be refunded because its settlement to the merchant has started");
        }
        if (payment.getStatus() != PaymentStatus.CAPTURED) {
            throw new BusinessRuleViolationException("PAYMENT_NOT_REFUNDABLE",
                    "Payment cannot be refunded in status: " + payment.getStatus());
        }
    }

    private void publishEvents(Payment payment, Refund refund) {
        boolean processed = refund.getStatus() == RefundStatus.PROCESSED;

        eventPublisher.publish(EventAggregateType.REFUND, refund.getId(),
                processed ? "REFUND_CREATED" : "REFUND_FAILED",
                Map.of("refundId", refund.getId().toString(),
                        "paymentId", payment.getId().toString(),
                        "merchantId", payment.getMerchantId().toString(),
                        "refundStatus", refund.getStatus().name(),
                        "amountUnits", refund.getAmount().getAmountUnits(),
                        "amountCurrency", refund.getAmount().getCurrency()));

        if (processed) {
            eventPublisher.publish(EventAggregateType.PAYMENT, payment.getId(), "PAYMENT_STATUS_CHANGED",
                    Map.of("orderId", payment.getOrder().getId().toString(),
                            "paymentId", payment.getId().toString(),
                            "merchantId", payment.getMerchantId().toString(),
                            "paymentStatus", payment.getStatus().name(),
                            "amountUnits", payment.getAmount().getAmountUnits(),
                            "amountCurrency", payment.getAmount().getCurrency(),
                            "paymentMethod", payment.getMethod()));
        }
    }
}
