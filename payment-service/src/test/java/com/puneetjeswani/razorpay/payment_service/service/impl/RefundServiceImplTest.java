package com.puneetjeswani.razorpay.payment_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.context.MerchantContext;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.enums.EventAggregateType;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentMethod;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.common_lib.enums.RefundStatus;
import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.common_lib.exception.ResourceNotFoundException;
import com.puneetjeswani.razorpay.payment_service.dto.response.RefundResponse;
import com.puneetjeswani.razorpay.payment_service.entity.OrderRecord;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.entity.Refund;
import com.puneetjeswani.razorpay.payment_service.gateway.PaymentGatewayRouter;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentResult;
import com.puneetjeswani.razorpay.payment_service.outbox.OutboxEventPublisher;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentTransitionLogRepository;
import com.puneetjeswani.razorpay.payment_service.repository.RefundRepository;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentStateMachine;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentTransitionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RefundServiceImplTest {

    private final UUID merchantId = UUID.randomUUID();

    private PaymentRepository paymentRepository;
    private RefundRepository refundRepository;
    private PaymentGatewayRouter gatewayRouter;
    private PaymentTransitionLogRepository transitionLogRepository;
    private OutboxEventPublisher eventPublisher;
    private RefundServiceImpl refundService;

    @BeforeEach
    void setUp() {
        paymentRepository = mock(PaymentRepository.class);
        refundRepository = mock(RefundRepository.class);
        gatewayRouter = mock(PaymentGatewayRouter.class);
        transitionLogRepository = mock(PaymentTransitionLogRepository.class);
        eventPublisher = mock(OutboxEventPublisher.class);
        refundService = new RefundServiceImpl(paymentRepository, refundRepository, gatewayRouter,
                new PaymentTransitionService(transitionLogRepository, new PaymentStateMachine(),
                        mock(MerchantContext.class)),
                eventPublisher);

        when(refundRepository.save(any(Refund.class))).thenAnswer(call -> {
            Refund refund = call.getArgument(0);
            refund.setId(UUID.randomUUID());
            return refund;
        });
    }

    @Test
    void capturedPaymentIsRefundedInFull() {
        Payment payment = givenPayment(PaymentStatus.CAPTURED);
        when(gatewayRouter.refund(PaymentMethod.UPI, payment.getId(), Money.inr(50000)))
                .thenReturn(new PaymentResult.Success("REFUND_REF"));

        RefundResponse response = refundService.refund(merchantId, payment.getId());

        assertEquals(RefundStatus.PROCESSED, response.status());
        assertEquals(Money.inr(50000), response.amount());
        assertEquals(PaymentStatus.REFUNDED, payment.getStatus());
        assertNotNull(payment.getRefundedAt());
        verify(transitionLogRepository).save(any());
        verify(eventPublisher).publish(eq(EventAggregateType.REFUND), eq(response.id()), eq("REFUND_CREATED"), any());
        verify(eventPublisher).publish(eq(EventAggregateType.PAYMENT), eq(payment.getId()),
                eq("PAYMENT_STATUS_CHANGED"), any());
    }

    @Test
    void failedRefundLeavesPaymentCaptured() {
        Payment payment = givenPayment(PaymentStatus.CAPTURED);
        when(gatewayRouter.refund(any(), any(), any()))
                .thenReturn(new PaymentResult.Failure("BANK_DOWN", "Bank is not reachable"));

        RefundResponse response = refundService.refund(merchantId, payment.getId());

        assertEquals(RefundStatus.FAILED, response.status());
        assertEquals("BANK_DOWN", response.errorCode());
        assertEquals(PaymentStatus.CAPTURED, payment.getStatus());
        assertNull(payment.getRefundedAt());
        verify(eventPublisher).publish(eq(EventAggregateType.REFUND), any(), eq("REFUND_FAILED"), any());
        verify(eventPublisher, never()).publish(eq(EventAggregateType.PAYMENT), any(), any(), any());
    }

    @Test
    void paymentPickedForSettlementIsNotRefunded() {
        Payment payment = givenPayment(PaymentStatus.CAPTURED);
        payment.setSettlementStartedAt(LocalDateTime.now());

        assertRejected(payment, "PAYMENT_SETTLEMENT_STARTED");
        assertEquals(PaymentStatus.CAPTURED, payment.getStatus());
    }

    @ParameterizedTest
    @CsvSource({
            "SETTLED, PAYMENT_SETTLEMENT_STARTED",
            "REFUNDED, PAYMENT_ALREADY_REFUNDED",
            "AUTHORIZED, PAYMENT_NOT_REFUNDABLE",
            "FAILED, PAYMENT_NOT_REFUNDABLE"
    })
    void onlyCapturedPaymentsCanBeRefunded(PaymentStatus status, String errorCode) {
        assertRejected(givenPayment(status), errorCode);
    }

    @Test
    void anotherMerchantsPaymentIsNotFound() {
        Payment payment = givenPayment(PaymentStatus.CAPTURED);

        assertThrows(ResourceNotFoundException.class,
                () -> refundService.refund(UUID.randomUUID(), payment.getId()));
        verifyNoInteractions(gatewayRouter);
    }

    private void assertRejected(Payment payment, String errorCode) {
        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> refundService.refund(merchantId, payment.getId()));
        assertEquals(errorCode, ex.getErrorCode());
        verifyNoInteractions(gatewayRouter, refundRepository, eventPublisher);
    }

    private Payment givenPayment(PaymentStatus status) {
        Payment payment = Payment.builder()
                .id(UUID.randomUUID())
                .order(OrderRecord.builder().id(UUID.randomUUID()).build())
                .merchantId(merchantId)
                .amount(Money.inr(50000))
                .method(PaymentMethod.UPI)
                .status(status)
                .build();
        when(paymentRepository.findByIdAndMerchantIdForUpdate(payment.getId(), merchantId))
                .thenReturn(Optional.of(payment));
        return payment;
    }
}
