package com.puneetjeswani.razorpay.payment_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.context.MerchantContext;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentActor;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentEvent;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.entity.PaymentTransitionLog;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentTransitionLogRepository;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentStateMachine;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentTransitionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentLookupServiceImplTest {

    private PaymentRepository paymentRepository;
    private PaymentTransitionLogRepository transitionLogRepository;
    private PaymentLookupServiceImpl service;

    @BeforeEach
    void setUp() {
        paymentRepository = mock(PaymentRepository.class);
        transitionLogRepository = mock(PaymentTransitionLogRepository.class);
        service = serviceWithDelay(2);
    }

    private PaymentLookupServiceImpl serviceWithDelay(int settlementDelayDays) {
        return new PaymentLookupServiceImpl(paymentRepository, new PaymentTransitionService(
                transitionLogRepository, new PaymentStateMachine(), mock(MerchantContext.class)),
                settlementDelayDays);
    }

    @Test
    void capturedPaymentIsSettledAndLogged() {
        Payment payment = payment(PaymentStatus.CAPTURED);

        markSettled(payment);

        assertEquals(PaymentStatus.SETTLED, payment.getStatus());
        assertNotNull(payment.getSettledAt());
        PaymentTransitionLog entry = onlyLogEntry();
        assertSame(payment, entry.getPayment());
        assertEquals(PaymentStatus.CAPTURED, entry.getFromStatus());
        assertEquals(PaymentEvent.SETTLE, entry.getEvent());
        assertEquals(PaymentStatus.SETTLED, entry.getToStatus());
        assertEquals(PaymentActor.SYSTEM, entry.getActor());
    }

    @Test
    void repeatedCallChangesNothing() {
        LocalDateTime settledAt = LocalDateTime.now().minusHours(1);
        Payment payment = payment(PaymentStatus.SETTLED);
        payment.setSettledAt(settledAt);

        markSettled(payment);

        assertEquals(PaymentStatus.SETTLED, payment.getStatus());
        assertEquals(settledAt, payment.getSettledAt());
        verify(transitionLogRepository, never()).save(any());
    }

    @Test
    void paymentThatCannotBeSettledIsLeftAloneAndTheRestAreSettled() {
        Payment failed = payment(PaymentStatus.FAILED);
        Payment captured = payment(PaymentStatus.CAPTURED);

        markSettled(failed, captured);

        assertEquals(PaymentStatus.FAILED, failed.getStatus());
        assertNull(failed.getSettledAt());
        assertEquals(PaymentStatus.SETTLED, captured.getStatus());
        assertSame(captured, onlyLogEntry().getPayment());
    }

    @Test
    void pickingPaymentsForSettlementMarksThemSoTheyCannotBeRefunded() {
        UUID merchantId = UUID.randomUUID();
        LocalDateTime earlier = LocalDateTime.now().minusDays(1);
        Payment fresh = payment(PaymentStatus.CAPTURED);
        fresh.setAmount(Money.inr(50000));
        Payment retried = payment(PaymentStatus.CAPTURED);
        retried.setAmount(Money.inr(50000));
        retried.setSettlementStartedAt(earlier);
        when(paymentRepository.findUnsettledCapturedBeforeForUpdate(eq(merchantId), eq(PaymentStatus.CAPTURED), any()))
                .thenReturn(List.of(fresh, retried));

        assertEquals(2, service.findUnsettledCapturedPayments(merchantId).size());

        assertNotNull(fresh.getSettlementStartedAt());
        assertEquals(earlier, retried.getSettlementStartedAt());
    }

    @Test
    void onlyPaymentsCapturedUpToTwoDaysAgoAreDue() {
        // Everything captured on day T (until midnight) is due on T+2; day T+1 is not due yet.
        assertEquals(LocalDate.now().minusDays(1).atStartOfDay(), cutoffUsedBy(service));
    }

    @Test
    void zeroDelaySettlesPaymentsCapturedToday() {
        assertEquals(LocalDate.now().plusDays(1).atStartOfDay(), cutoffUsedBy(serviceWithDelay(0)));
    }

    @Test
    void negativeDelayIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> serviceWithDelay(-1));
    }

    private LocalDateTime cutoffUsedBy(PaymentLookupServiceImpl lookupService) {
        UUID merchantId = UUID.randomUUID();
        lookupService.findUnsettledCapturedPayments(merchantId);
        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(paymentRepository).findUnsettledCapturedBeforeForUpdate(
                eq(merchantId), eq(PaymentStatus.CAPTURED), cutoff.capture());
        return cutoff.getValue();
    }

    private void markSettled(Payment... payments) {
        List<UUID> ids = Arrays.stream(payments).map(Payment::getId).toList();
        when(paymentRepository.findAllByIdForUpdate(ids)).thenReturn(List.of(payments));
        service.markSettled(ids);
    }

    private PaymentTransitionLog onlyLogEntry() {
        ArgumentCaptor<PaymentTransitionLog> entry = ArgumentCaptor.forClass(PaymentTransitionLog.class);
        verify(transitionLogRepository).save(entry.capture());
        return entry.getValue();
    }

    private static Payment payment(PaymentStatus status) {
        return Payment.builder().id(UUID.randomUUID()).status(status).build();
    }
}
