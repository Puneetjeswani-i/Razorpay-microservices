package com.puneetjeswani.razorpay.payment_service.job;

import com.puneetjeswani.razorpay.common_lib.context.MerchantContext;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.enums.EventAggregateType;
import com.puneetjeswani.razorpay.common_lib.enums.OrderStatus;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentMethod;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.payment_service.entity.OrderRecord;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.entity.PaymentTransitionLog;
import com.puneetjeswani.razorpay.payment_service.gateway.PaymentGatewayRouter;
import com.puneetjeswani.razorpay.payment_service.mapper.PaymentMapper;
import com.puneetjeswani.razorpay.payment_service.outbox.OutboxEventPublisher;
import com.puneetjeswani.razorpay.payment_service.repository.OrderRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentTransitionLogRepository;
import com.puneetjeswani.razorpay.payment_service.saga.PaymentAuthorizationRecorder;
import com.puneetjeswani.razorpay.payment_service.service.impl.PaymentServiceImpl;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentStateMachine;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentTransitionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StuckPaymentExpiryJobTest {

    private PaymentRepository paymentRepository;
    private PaymentTransitionLogRepository transitionLogRepository;
    private OutboxEventPublisher eventPublisher;
    private StuckPaymentExpiryJob job;

    @BeforeEach
    void setUp() {
        paymentRepository = mock(PaymentRepository.class);
        transitionLogRepository = mock(PaymentTransitionLogRepository.class);
        eventPublisher = mock(OutboxEventPublisher.class);
        PaymentTransitionService transitionService = new PaymentTransitionService(
                transitionLogRepository, new PaymentStateMachine(), mock(MerchantContext.class));
        PaymentServiceImpl paymentService = new PaymentServiceImpl(mock(OrderRepository.class), paymentRepository,
                mock(PaymentGatewayRouter.class), mock(PaymentMapper.class), transitionService, eventPublisher,
                mock(PaymentAuthorizationRecorder.class));
        job = new StuckPaymentExpiryJob(paymentRepository, paymentService, Duration.ofMinutes(10));
    }

    @Test
    void stuckPaymentIsFailedAndLogged() {
        Payment payment = payment(PaymentStatus.AUTHORIZING);
        givenStuck(payment);
        when(paymentRepository.findByIdForUpdate(payment.getId())).thenReturn(Optional.of(payment));

        job.expireStuckPayments();

        assertEquals(PaymentStatus.FAILED, payment.getStatus());
        assertEquals(StuckPaymentExpiryJob.TIMEOUT_ERROR_CODE, payment.getErrorCode());
        assertEquals(OrderStatus.ATTEMPTED, payment.getOrder().getOrderStatus());
        verify(transitionLogRepository).save(any(PaymentTransitionLog.class));
        verify(eventPublisher).publish(eq(EventAggregateType.PAYMENT), eq(payment.getId()),
                eq("PAYMENT_STATUS_CHANGED"), any());
    }

    @Test
    void onlyPaymentsOlderThanTheTimeoutAreSelected() {
        LocalDateTime before = LocalDateTime.now().minusMinutes(10);
        givenStuck();

        job.expireStuckPayments();

        LocalDateTime after = LocalDateTime.now().minusMinutes(10);
        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(paymentRepository).findByStatusAndCreatedAtBefore(eq(PaymentStatus.AUTHORIZING), cutoff.capture());
        assertFalse(cutoff.getValue().isBefore(before));
        assertFalse(cutoff.getValue().isAfter(after));
    }

    @Test
    void paymentCapturedInTheMeantimeIsLeftAlone() {
        Payment stale = payment(PaymentStatus.AUTHORIZING);
        Payment current = payment(PaymentStatus.CAPTURED);
        givenStuck(stale);
        when(paymentRepository.findByIdForUpdate(stale.getId())).thenReturn(Optional.of(current));

        job.expireStuckPayments();

        assertEquals(PaymentStatus.CAPTURED, current.getStatus());
        assertNull(current.getErrorCode());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void oneBrokenPaymentDoesNotStopTheOthers() {
        Payment broken = payment(PaymentStatus.AUTHORIZING);
        Payment working = payment(PaymentStatus.AUTHORIZING);
        givenStuck(broken, working);
        when(paymentRepository.findByIdForUpdate(broken.getId())).thenThrow(new IllegalStateException("db error"));
        when(paymentRepository.findByIdForUpdate(working.getId())).thenReturn(Optional.of(working));

        job.expireStuckPayments();

        assertEquals(PaymentStatus.FAILED, working.getStatus());
    }

    private void givenStuck(Payment... payments) {
        when(paymentRepository.findByStatusAndCreatedAtBefore(eq(PaymentStatus.AUTHORIZING), any()))
                .thenReturn(List.of(payments));
    }

    private static Payment payment(PaymentStatus status) {
        UUID merchantId = UUID.randomUUID();
        OrderRecord order = OrderRecord.builder()
                .id(UUID.randomUUID())
                .merchantId(merchantId)
                .amount(Money.inr(50000))
                .orderStatus(OrderStatus.ATTEMPTED)
                .build();
        return Payment.builder()
                .id(UUID.randomUUID())
                .order(order)
                .merchantId(merchantId)
                .amount(Money.inr(50000))
                .method(PaymentMethod.UPI)
                .idempotencyKey("key-" + UUID.randomUUID())
                .status(status)
                .build();
    }
}
