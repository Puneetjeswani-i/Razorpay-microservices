package com.puneetjeswani.razorpay.payment_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.dto.FindOrCreateCustomerRequest;
import com.puneetjeswani.razorpay.common_lib.enums.EventAggregateType;
import com.puneetjeswani.razorpay.common_lib.enums.OrderStatus;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.common_lib.exception.DuplicateResourceException;
import com.puneetjeswani.razorpay.common_lib.exception.ResourceNotFoundException;
import com.puneetjeswani.razorpay.payment_service.client.CustomerServiceClient;
import com.puneetjeswani.razorpay.payment_service.dto.request.CreateOrderRequest;
import com.puneetjeswani.razorpay.payment_service.dto.response.OrderResponse;
import com.puneetjeswani.razorpay.payment_service.dto.response.PaymentResponse;
import com.puneetjeswani.razorpay.payment_service.entity.OrderRecord;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.mapper.OrderMapper;
import com.puneetjeswani.razorpay.payment_service.mapper.PaymentMapper;
import com.puneetjeswani.razorpay.payment_service.outbox.OutboxEventPublisher;
import com.puneetjeswani.razorpay.payment_service.repository.OrderRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.service.OrderService;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMapper paymentMapper;
    private final OrderMapper orderMapper;
    private final CustomerServiceClient customerServiceClient;
    private final OutboxEventPublisher eventPublisher;
    private final OrderPersistenceService orderPersistenceService;

    private static final Set<PaymentStatus> IN_FLIGHT_STATUSES = EnumSet.of(
            PaymentStatus.CREATED, PaymentStatus.AUTHORIZING,
            PaymentStatus.AUTHORIZED, PaymentStatus.CAPTURING);

    @Value("${payment.order.default-order-expiry-minutes:30}")
    private int defaultOrderExpiryMinutes;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @CircuitBreaker(name = "merchant-service")
    @Retry(name = "merchant-service")
    public OrderResponse create(UUID merchantId, CreateOrderRequest request) {
        if (request.receipt() != null && orderRepository.existsByMerchantIdAndReceipt(merchantId, request.receipt())) {
            throw new DuplicateResourceException("ORDER_RECEIPT_DUPLICATE", "Order with receipt already exists: " + request.receipt());
        }

        UUID customerId = null;
        if (request.customer() != null) {
            customerId = customerServiceClient.findOrCreate(
                    new FindOrCreateCustomerRequest(merchantId,
                            request.customer().email(),
                            request.customer().name(),
                            request.customer().phone())
            );
        }

        return orderPersistenceService.persist(merchantId, request, customerId, defaultOrderExpiryMinutes);
    }

    @Override
    public OrderResponse getById(UUID merchantId, UUID orderId) {
        OrderRecord order = orderRepository.findByIdAndMerchantId(orderId, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
        return orderMapper.toResponse(order);
    }

    @Override
    @Transactional
    public OrderResponse cancel(UUID merchantId, UUID orderId) {
        // Lock the order like payment and capture do, so a capture that commits PAID at the same
        // time cannot be overwritten with CANCELLED.
        OrderRecord order = orderRepository.findByIdAndMerchantIdForUpdate(orderId, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));

        if (order.getOrderStatus() == OrderStatus.CANCELLED || order.getOrderStatus() == OrderStatus.PAID) {
            throw new BusinessRuleViolationException("ORDER_CANNOT_CANCEL",
                    "Cannot cancel order with status: " + order.getOrderStatus().name());
        }

        // A payment still running could hold the customer's money on an order nobody can capture.
        if (paymentRepository.existsByOrder_IdAndStatusIn(order.getId(), IN_FLIGHT_STATUSES)) {
            throw new BusinessRuleViolationException("PAYMENT_IN_PROGRESS",
                    "Cannot cancel order while a payment for it is still in progress");
        }

        order.setOrderStatus(OrderStatus.CANCELLED);
        order = orderRepository.save(order);

        eventPublisher.publish(EventAggregateType.ORDER, order.getId(), "ORDER_CANCELLED",
                Map.of("orderId", order.getId(),
                        "merchantId", merchantId.toString(),
                        "orderStatus", order.getOrderStatus().name(),
                        "amountUnits", order.getAmount().getAmountUnits(),
                        "amountCurrency", order.getAmount().getCurrency()
                )
        );

        return orderMapper.toResponse(order);
    }

    @Override
    public List<PaymentResponse> listPayments(UUID merchantId, UUID orderId) {
        OrderRecord order = orderRepository.findByIdAndMerchantId(orderId, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));

        List<Payment> paymentList = paymentRepository.findByOrder_Id(order.getId());
        return paymentMapper.toResponseList(paymentList);
    }
}
