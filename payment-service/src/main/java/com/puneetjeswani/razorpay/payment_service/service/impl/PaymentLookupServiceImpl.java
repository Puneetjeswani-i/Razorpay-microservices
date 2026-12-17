package com.puneetjeswani.razorpay.payment_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.dto.PaymentSettlementView;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentEvent;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.common_lib.exception.InvalidStateTransitionException;
import com.puneetjeswani.razorpay.payment_service.api.PaymentLookupService;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.statemachine.PaymentTransitionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentLookupServiceImpl implements PaymentLookupService {

    private final PaymentRepository paymentRepository;
    private final PaymentTransitionService paymentTransitionService;

    @Override
    @Transactional
    public List<PaymentSettlementView> findUnsettledCapturedPayments(UUID merchantId) {
        List<Payment> paymentList = paymentRepository
                .findByMerchantIdAndStatusForUpdate(merchantId, PaymentStatus.CAPTURED);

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













