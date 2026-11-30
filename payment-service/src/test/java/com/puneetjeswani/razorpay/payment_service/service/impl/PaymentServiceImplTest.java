package com.puneetjeswani.razorpay.payment_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.context.MerchantContext;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.enums.OrderStatus;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentMethod;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.payment_service.entity.OrderRecord;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.gateway.PaymentGatewayRouter;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentResult;
import com.puneetjeswani.razorpay.payment_service.mapper.PaymentMapper;
import com.puneetjeswani.razorpay.payment_service.outbox.OutboxEventPublisher;
import com.puneetjeswani.razorpay.payment_service.repository.OrderRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentTransitionLogRepository;
import com.puneetjeswani.razorpay.payment_service.saga.PaymentAuthorizationRecorder;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentStateMachine;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentTransitionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentServiceImplTest {

    private final UUID merchantId = UUID.randomUUID();

    private OrderRepository orderRepository;
    private PaymentRepository paymentRepository;
    private PaymentGatewayRouter gatewayRouter;
    private PaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        gatewayRouter = mock(PaymentGatewayRouter.class);
        PaymentTransitionService transitionService = new PaymentTransitionService(
                mock(PaymentTransitionLogRepository.class), new PaymentStateMachine(), mock(MerchantContext.class));

        paymentService = new PaymentServiceImpl(orderRepository, paymentRepository, gatewayRouter,
                mock(PaymentMapper.class), transitionService, mock(OutboxEventPublisher.class),
                mock(PaymentAuthorizationRecorder.class));

        when(paymentRepository.save(any(Payment.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void approvedPaymentIsReleasedWhenOrderIsAlreadyPaid() {
        OrderRecord order = order(OrderStatus.PAID);
        Payment payment = payment(order, PaymentStatus.AUTHORIZING);
        givenLocked(order, payment);

        paymentService.resolveAuthorization(payment.getId(), true, "BANK_REF", null, null);

        assertEquals(PaymentStatus.CANCELLED, payment.getStatus());
        assertEquals("ORDER_NOT_PAYABLE", payment.getErrorCode());
        assertEquals(OrderStatus.PAID, order.getOrderStatus());
        verify(gatewayRouter, never()).capture(any(), any());
    }

    @Test
    void approvedPaymentIsReleasedWhenOrderWasCancelled() {
        OrderRecord order = order(OrderStatus.CANCELLED);
        Payment payment = payment(order, PaymentStatus.AUTHORIZING);
        givenLocked(order, payment);

        paymentService.resolveAuthorization(payment.getId(), true, "BANK_REF", null, null);

        assertEquals(PaymentStatus.CANCELLED, payment.getStatus());
        verify(gatewayRouter, never()).capture(any(), any());
    }

    @Test
    void approvedPaymentIsCapturedAndOrderMarkedPaid() {
        OrderRecord order = order(OrderStatus.ATTEMPTED);
        Payment payment = payment(order, PaymentStatus.AUTHORIZING);
        givenLocked(order, payment);
        when(gatewayRouter.capture(PaymentMethod.UPI, payment.getId()))
                .thenReturn(new PaymentResult.Success("BANK_REF"));

        paymentService.resolveAuthorization(payment.getId(), true, "BANK_REF", null, null);

        assertEquals(PaymentStatus.CAPTURED, payment.getStatus());
        assertEquals(OrderStatus.PAID, order.getOrderStatus());
    }

    @Test
    void manualCaptureIsRejectedWhenOrderIsAlreadyPaid() {
        OrderRecord order = order(OrderStatus.PAID);
        Payment payment = payment(order, PaymentStatus.AUTHORIZED);
        givenLocked(order, payment);

        BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class,
                () -> paymentService.capture(merchantId, payment.getId()));

        assertEquals("ORDER_NOT_PAYABLE", ex.getErrorCode());
        assertEquals(PaymentStatus.AUTHORIZED, payment.getStatus());
        verify(gatewayRouter, never()).capture(any(), any());
    }

    @Test
    void manualCaptureMarksOrderPaid() {
        OrderRecord order = order(OrderStatus.ATTEMPTED);
        Payment payment = payment(order, PaymentStatus.AUTHORIZED);
        givenLocked(order, payment);
        when(gatewayRouter.capture(PaymentMethod.UPI, payment.getId()))
                .thenReturn(new PaymentResult.Success("BANK_REF"));

        paymentService.capture(merchantId, payment.getId());

        assertEquals(PaymentStatus.CAPTURED, payment.getStatus());
        assertEquals(OrderStatus.PAID, order.getOrderStatus());
    }

    private void givenLocked(OrderRecord order, Payment payment) {
        when(paymentRepository.findByIdForUpdate(payment.getId())).thenReturn(Optional.of(payment));
        when(paymentRepository.findByIdAndMerchantIdForUpdate(payment.getId(), merchantId))
                .thenReturn(Optional.of(payment));
        when(orderRepository.findByIdAndMerchantIdForUpdate(order.getId(), merchantId))
                .thenReturn(Optional.of(order));
    }

    private OrderRecord order(OrderStatus status) {
        return OrderRecord.builder()
                .id(UUID.randomUUID())
                .merchantId(merchantId)
                .amount(Money.inr(50000))
                .orderStatus(status)
                .build();
    }

    private Payment payment(OrderRecord order, PaymentStatus status) {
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
