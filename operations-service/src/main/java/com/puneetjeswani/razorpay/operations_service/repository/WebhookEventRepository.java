package com.puneetjeswani.razorpay.operations_service.repository;

import com.puneetjeswani.razorpay.common_lib.enums.WebhookEventStatus;
import com.puneetjeswani.razorpay.operations_service.entity.WebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {
    List<WebhookEvent> findByStatusInAndNextRetryAtBefore(Collection<WebhookEventStatus> statuses, LocalDateTime dueBefore);
}
