package com.puneetjeswani.razorpay.payment_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.enums.EventAggregateType;
import com.puneetjeswani.razorpay.common_lib.enums.OrderStatus;
import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.common_lib.exception.ResourceNotFoundException;
import com.puneetjeswani.razorpay.payment_service.client.CustomerServiceClient;
import com.puneetjeswani.razorpay.payment_service.entity.OrderRecord;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.mapper.OrderMapper;
import com.puneetjeswani.razorpay.payment_service.mapper.PaymentMapper;
import com.puneetjeswani.razorpay.payment_service.outbox.OutboxEventPublisher;
import com.puneetjeswani.razorpay.payment_service.repository.OrderRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderServiceImplTest {

    private final UUID merchantId = UUID.randomUUID();

    private OrderRepository orderRepository;
    private PaymentRepository paymentRepository;
    private PaymentMapper paymentMapper;
    private OutboxEventPublisher eventPublisher;
    private OrderServiceImpl orderService;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        paymentMapper = mock(PaymentMapper.class);
        eventPublisher = mock(OutboxEventPublisher.class);
        orderService = new OrderServiceImpl(orderRepository, paymentRepository, paymentMapper,
                mock(OrderMapper.class), mock(CustomerServiceClient.class), eventPublisher,
                mock(OrderPersistenceService.class));

        when(orderRepository.save(any(OrderRecord.class))).thenAnswer(call -> call.getArgument(0));
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"CREATED", "ATTEMPTED"})
    void openOrderWithNoRunningPaymentIsCancelled(OrderStatus status) {
        OrderRecord order = givenLockedOrder(status);

        orderService.cancel(merchantId, order.getId());

        assertEquals(OrderStatus.CANCELLED, order.getOrderStatus());
        verify(orderRepository).save(order);
        verify(eventPublisher).publish(eq(EventAggregateType.ORDER), eq(order.getId()),
                eq("ORDER_CANCELLED"), anyMap());
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"PAID", "CANCELLED"})
    void paidOrCancelledOrderCannotBeCancelled(OrderStatus status) {
        OrderRecord order = givenLockedOrder(status);

        BusinessRuleViolationException error = assertThrows(BusinessRuleViolationException.class,
                () -> orderService.cancel(merchantId, order.getId()));

        assertEquals("ORDER_CANNOT_CANCEL", error.getErrorCode());
        assertEquals(status, order.getOrderStatus());
        verify(orderRepository, never()).save(any());
        verify(eventPublisher, never()).publish(any(), any(), anyString(), anyMap());
    }

    @Test
    void orderWithRunningPaymentCannotBeCancelled() {
        OrderRecord order = givenLockedOrder(OrderStatus.ATTEMPTED);
        when(paymentRepository.existsByOrder_IdAndStatusIn(eq(order.getId()), anyCollection()))
                .thenReturn(true);

        BusinessRuleViolationException error = assertThrows(BusinessRuleViolationException.class,
                () -> orderService.cancel(merchantId, order.getId()));

        assertEquals("PAYMENT_IN_PROGRESS", error.getErrorCode());
        assertEquals(OrderStatus.ATTEMPTED, order.getOrderStatus());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void cancelReadsTheOrderWithALock() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdAndMerchantIdForUpdate(orderId, merchantId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> orderService.cancel(merchantId, orderId));

        verify(orderRepository).findByIdAndMerchantIdForUpdate(orderId, merchantId);
        verify(orderRepository, never()).findByIdAndMerchantId(any(), any());
    }

    @Test
    void anotherMerchantsOrderIsNotFound() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdAndMerchantId(orderId, merchantId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> orderService.getById(merchantId, orderId));
        assertThrows(ResourceNotFoundException.class, () -> orderService.listPayments(merchantId, orderId));
    }

    @Test
    void listPaymentsLooksUpPaymentsByOrderId() {
        OrderRecord order = givenOrder(OrderStatus.ATTEMPTED);
        when(orderRepository.findByIdAndMerchantId(order.getId(), merchantId)).thenReturn(Optional.of(order));
        List<Payment> payments = List.of(new Payment());
        when(paymentRepository.findByOrder_Id(order.getId())).thenReturn(payments);

        orderService.listPayments(merchantId, order.getId());

        verify(paymentMapper).toResponseList(payments);
    }

    private OrderRecord givenLockedOrder(OrderStatus status) {
        OrderRecord order = givenOrder(status);
        when(orderRepository.findByIdAndMerchantIdForUpdate(order.getId(), merchantId))
                .thenReturn(Optional.of(order));
        return order;
    }

    private OrderRecord givenOrder(OrderStatus status) {
        return OrderRecord.builder()
                .id(UUID.randomUUID())
                .merchantId(merchantId)
                .amount(Money.inr(50000))
                .orderStatus(status)
                .expiresAt(LocalDateTime.now().plusMinutes(30))
                .build();
    }
}
