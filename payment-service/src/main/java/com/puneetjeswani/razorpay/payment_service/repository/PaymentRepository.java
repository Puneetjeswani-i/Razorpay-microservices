package com.puneetjeswani.razorpay.payment_service.repository;

import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.payment_service.entity.OrderRecord;
import com.puneetjeswani.razorpay.payment_service.entity.Payment;
import io.micrometer.observation.ObservationFilter;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    List<Payment> findByOrder_Id(UUID orderId);

    Optional<Payment> findByIdAndMerchantId(UUID paymentId, UUID merchantId);

    List<Payment> findByStatusAndCreatedAtBefore(PaymentStatus paymentStatus, LocalDateTime globalWindow);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :paymentId and p.merchantId = :merchantId")
    Optional<Payment> findByIdAndMerchantIdForUpdate(UUID paymentId, UUID merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :paymentId")
    Optional<Payment> findByIdForUpdate(UUID paymentId);

    // Ordered, so two calls locking the same payments cannot deadlock each other.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id in :paymentIds order by p.id")
    List<Payment> findAllByIdForUpdate(Collection<UUID> paymentIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.merchantId = :merchantId and p.status = :paymentStatus and p.settledAt is null"
            + " and p.capturedAt < :capturedBefore")
    List<Payment> findUnsettledCapturedBeforeForUpdate(UUID merchantId, PaymentStatus paymentStatus,
                                                       LocalDateTime capturedBefore);

    Optional<Payment> findByMerchantIdAndIdempotencyKey(UUID merchantId, String idempotencyKey);

    boolean existsByOrder_IdAndStatusIn(UUID orderId, Collection<PaymentStatus> statuses);
}
