package com.puneetjeswani.razorpay.payment_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.dto.PaymentSettlementView;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentEvent;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.common_lib.exception.InvalidStateTransitionException;
import com.puneetjeswani.razorpay.payment_service.api.PaymentLookupService;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentTransitionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class PaymentLookupServiceImpl implements PaymentLookupService {

    private final PaymentRepository paymentRepository;
    private final PaymentTransitionService paymentTransitionService;
    private final int settlementDelayDays;

    public PaymentLookupServiceImpl(PaymentRepository paymentRepository,
                                    PaymentTransitionService paymentTransitionService,
                                    @Value("${payment.settlement-delay-days:2}") int settlementDelayDays) {
        if (settlementDelayDays < 0) {
            throw new IllegalArgumentException("payment.settlement-delay-days cannot be negative");
        }
        this.paymentRepository = paymentRepository;
        this.paymentTransitionService = paymentTransitionService;
        this.settlementDelayDays = settlementDelayDays;
    }

    @Override
    @Transactional
    public List<PaymentSettlementView> findUnsettledCapturedPayments(UUID merchantId) {
        // T+N: a payment captured on day T is due on day T+N, at whatever time of day it was captured.
        // These are calendar days; weekends and bank holidays are not skipped.
        LocalDateTime capturedBefore = LocalDate.now().minusDays(settlementDelayDays).plusDays(1).atStartOfDay();
        List<Payment> paymentList = paymentRepository
                .findUnsettledCapturedBeforeForUpdate(merchantId, PaymentStatus.CAPTURED, capturedBefore);

        // These payments are about to be paid to the merchant. Marking them while the rows are locked
        // stops a refund from slipping in before the bank transfer finishes.
        LocalDateTime now = LocalDateTime.now();
        for (Payment payment : paymentList) {
            if (payment.getSettlementStartedAt() == null) {
                payment.setSettlementStartedAt(now);
            }
        }

        return paymentList.stream()
                .map(p -> new PaymentSettlementView(
                        p.getId(),
                        p.getAmount().getAmountUnits(),
                        0, // only full refunds exist, and a refunded payment is no longer CAPTURED
                        p.getAmount().getCurrency()))
                .toList();
    }

    @Override
    @Transactional
    public void markSettled(List<UUID> paymentList) {
        LocalDateTime now = LocalDateTime.now();
        List<Payment> payments = paymentRepository.findAllByIdForUpdate(paymentList);
        for (Payment payment : payments) {
            if (payment.getStatus() == PaymentStatus.SETTLED) {
                continue; // operations-service retries this call, so a repeat must change nothing
            }
            try {
                paymentTransitionService.apply(payment, PaymentEvent.SETTLE);
            } catch (InvalidStateTransitionException e) {
                // The bank transfer is already done. Failing the whole batch would leave the other
                // payments CAPTURED, and they would be paid out again in the next settlement.
                log.error("Cannot mark payment as settled, paymentId: {}, status: {}",
                        payment.getId(), payment.getStatus());
                continue;
            }
            payment.setSettledAt(now);
        }
        paymentRepository.saveAll(payments);
    }
}













