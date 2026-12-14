package com.puneetjeswani.razorpay.payment_service.job;

import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import com.puneetjeswani.razorpay.payment_service.repository.PaymentRepository;
import com.puneetjeswani.razorpay.payment_service.service.PaymentService;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Fails payments whose bank callback never arrived. Until a payment leaves AUTHORIZING, its order
 * accepts no other payment.
 */
@Component
@Slf4j
public class StuckPaymentExpiryJob {

    static final String TIMEOUT_ERROR_CODE = "PAYMENT_TIMED_OUT";

    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final Duration authorizationTimeout;

    public StuckPaymentExpiryJob(PaymentRepository paymentRepository, PaymentService paymentService,
                                 @Value("${payment.authorization-timeout:10m}") Duration authorizationTimeout) {
        this.paymentRepository = paymentRepository;
        this.paymentService = paymentService;
        this.authorizationTimeout = authorizationTimeout;
    }

    @Scheduled(fixedDelayString = "${payment.expiry-poll-interval-ms:60000}")
    @SchedulerLock(name = "payment-service-stuck-payment-expiry", lockAtMostFor = "5m", lockAtLeastFor = "1s")
    public void expireStuckPayments() {
        List<Payment> stuck = paymentRepository.findByStatusAndCreatedAtBefore(
                PaymentStatus.AUTHORIZING, LocalDateTime.now().minus(authorizationTimeout));

        for (Payment payment : stuck) {
            try {
                // Locks the payment and checks its status again, so a callback that arrives at the
                // same moment is not overwritten.
                paymentService.resolveAuthorization(payment.getId(), false, null, TIMEOUT_ERROR_CODE,
                        "The bank did not respond in time");
                log.info("Expiry handled for stuck payment, paymentId: {}", payment.getId());
            } catch (Exception e) {
                // One payment that cannot be updated must not stop the rest of the batch.
                log.error("Could not expire stuck payment, paymentId: {}", payment.getId(), e);
            }
        }
    }
}
