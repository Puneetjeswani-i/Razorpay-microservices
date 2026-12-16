package com.puneetjeswani.razorpay.operations_service.webhook;

import com.puneetjeswani.razorpay.common_lib.enums.WebhookEventStatus;
import com.puneetjeswani.razorpay.operations_service.entity.WebhookEvent;
import com.puneetjeswani.razorpay.operations_service.repository.WebhookEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebhookReconcileTest {

    @Mock
    private WebhookRetryQueue retryQueue;
    @Mock
    private WebhookEventRepository webhookEventRepository;
    @Mock
    private WebhookDeliverExecutor deliverExecutor;

    private final List<WebhookEvent> stored = new ArrayList<>();
    private WebhookDeliveryScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new WebhookDeliveryScheduler(retryQueue, webhookEventRepository, deliverExecutor);

        // answers the query the way the database would
        when(webhookEventRepository.findByStatusInAndNextRetryAtBefore(any(), any())).thenAnswer(call -> {
            Collection<WebhookEventStatus> statuses = call.getArgument(0);
            LocalDateTime dueBefore = call.getArgument(1);
            return stored.stream()
                    .filter(event -> statuses.contains(event.getStatus()))
                    .filter(event -> event.getNextRetryAt().isBefore(dueBefore))
                    .toList();
        });
    }

    @Test
    void queuesOverduePendingAndFailedEventsAgain() {
        WebhookEvent pending = store(WebhookEventStatus.PENDING, LocalDateTime.now().minusMinutes(5));
        WebhookEvent failed = store(WebhookEventStatus.FAILED, LocalDateTime.now().minusMinutes(5));

        scheduler.reconcileFromDatabase();

        verify(retryQueue).enqueueIfAbsent(pending.getId(), pending.getNextRetryAt());
        verify(retryQueue).enqueueIfAbsent(failed.getId(), failed.getNextRetryAt());
    }

    @Test
    void leavesDeliveredAndDeadEventsAlone() {
        store(WebhookEventStatus.DELIVERED, LocalDateTime.now().minusMinutes(5));
        store(WebhookEventStatus.DEAD, LocalDateTime.now().minusMinutes(5));

        scheduler.reconcileFromDatabase();

        verifyNoMoreInteractions(retryQueue);
    }

    @Test
    void leavesEventsThatAreNotDueOrMayBeInDelivery() {
        store(WebhookEventStatus.FAILED, LocalDateTime.now().plusMinutes(5));
        store(WebhookEventStatus.FAILED, LocalDateTime.now().minusSeconds(10));
        store(WebhookEventStatus.PENDING, LocalDateTime.now().minusSeconds(10));

        scheduler.reconcileFromDatabase();

        verifyNoMoreInteractions(retryQueue);
    }

    private WebhookEvent store(WebhookEventStatus status, LocalDateTime nextRetryAt) {
        WebhookEvent event = WebhookEvent.builder()
                .id(UUID.randomUUID())
                .status(status)
                .nextRetryAt(nextRetryAt)
                .build();
        stored.add(event);
        return event;
    }
}
