package com.puneetjeswani.razorpay.payment_service.saga;

import com.puneetjeswani.razorpay.common_lib.context.MerchantContext;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.enums.OrderStatus;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentMethod;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.payment_service.dto.request.PaymentInitRequest;
import com.puneetjeswani.razorpay.payment_service.entity.OrderRecord;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.mapper.PaymentMapper;
import com.puneetjeswani.razorpay.payment_service.outbox.OutboxEventPublisher;
import com.puneetjeswani.razorpay.payment_service.repository.OrderRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentTransitionLogRepository;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentStateMachine;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentTransitionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentAuthorizationRecorderTest {

    private final UUID merchantId = UUID.randomUUID();

    private OrderRepository orderRepository;
    private PaymentRepository paymentRepository;
    private PaymentAuthorizationRecorder recorder;
    private OrderRecord order;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        PaymentTransitionService transitionService = new PaymentTransitionService(
                mock(PaymentTransitionLogRepository.class), new PaymentStateMachine(), mock(MerchantContext.class));
        recorder = new PaymentAuthorizationRecorder(orderRepository, paymentRepository, transitionService,
                mock(OutboxEventPublisher.class), mock(PaymentMapper.class));

        order = OrderRecord.builder()
                .id(UUID.randomUUID())
                .merchantId(merchantId)
                .amount(Money.inr(50000))
                .orderStatus(OrderStatus.ATTEMPTED)
                .build();
        when(orderRepository.findByIdAndMerchantIdForUpdate(order.getId(), merchantId))
                .thenReturn(Optional.of(order));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void rejectsNewPaymentWhileAnotherIsInFlight() {
        when(paymentRepository.existsByOrder_IdAndStatusIn(eq(order.getId()), anyCollection())).thenReturn(true);

        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> recorder.recordPayment(merchantId, request(), "retry-key"));

        assertEquals("PAYMENT_IN_PROGRESS", ex.getErrorCode());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void allowsRetryWhenEarlierAttemptsFailed() {
        when(paymentRepository.existsByOrder_IdAndStatusIn(eq(order.getId()), anyCollection())).thenReturn(false);

        Payment payment = recorder.recordPayment(merchantId, request(), "retry-key");

        assertEquals(PaymentStatus.AUTHORIZING, payment.getStatus());
        assertEquals(1, order.getAttempts());
    }

    @Test
    void rejectsPaymentForPaidOrder() {
        order.setOrderStatus(OrderStatus.PAID);

        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> recorder.recordPayment(merchantId, request(), "retry-key"));

        assertEquals("ORDER_NOT_PAYABLE", ex.getErrorCode());
    }

    @Test
    void rejectsPaymentForExpiredOrder() {
        order.setExpiresAt(LocalDateTime.now().minusMinutes(1));

        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> recorder.recordPayment(merchantId, request(), "late-key"));

        assertEquals("ORDER_EXPIRED", ex.getErrorCode());
        assertEquals(0, order.getAttempts());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void allowsPaymentBeforeOrderExpires() {
        order.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        when(paymentRepository.existsByOrder_IdAndStatusIn(eq(order.getId()), anyCollection())).thenReturn(false);

        Payment payment = recorder.recordPayment(merchantId, request(), "on-time-key");

        assertEquals(PaymentStatus.AUTHORIZING, payment.getStatus());
    }

    private PaymentInitRequest request() {
        return new PaymentInitRequest(order.getId(), PaymentMethod.UPI, null);
    }
}
