package com.puneetjeswani.razorpay.operations_service.webhook;

import com.puneetjeswani.razorpay.common_lib.enums.WebhookEventStatus;
import com.puneetjeswani.razorpay.operations_service.entity.WebhookEvent;
import com.puneetjeswani.razorpay.operations_service.repository.WebhookEventRepository;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@Component
@RequiredArgsConstructor
public class WebhookDeliveryScheduler {

    private final WebhookRetryQueue retryQueue;
    private final WebhookEventRepository webhookEventRepository;
    private final WebhookDeliverExecutor deliverExecutor;

    private ExecutorService virtualThreadExecutor;

    @PostConstruct
    void init() {
        virtualThreadExecutor = Executors.newVirtualThreadPerTaskExecutor();
    }

    @PreDestroy
    void shutdown() {
        virtualThreadExecutor.shutdown();
    }

    @Value("${app.webhook.delivery.poll-batch-size:100}")
    private int batchSize = 100;

    // An event being delivered is out of Redis but still looks due in the database. Waiting longer than
    // a delivery can take keeps the reconcile job from queueing it again and sending it twice.
    @Value("${app.webhook.delivery.reconcile-grace:60s}")
    private Duration reconcileGrace = Duration.ofSeconds(60);

    @Scheduled(fixedDelay = 1000)
    @SchedulerLock(name = "operations-service-webhook-delivery-poll-and-deliver", lockAtMostFor = "10s", lockAtLeastFor = "1s")
    public void pollAndDeliver() {
        Set<UUID> due = retryQueue.pollDue(batchSize);

        if (due.isEmpty()) return;

        for (UUID webhookEventId: due) {
            virtualThreadExecutor.submit(() -> {
                deliverExecutor.deliver(webhookEventId);
            });
        }
    }

    // Puts overdue events back in Redis when it lost them: new ones (PENDING) and ones waiting for a retry (FAILED).
    @Scheduled(fixedDelay = 10000)
    @SchedulerLock(name = "operations-service-webhook-delivery-reconcile-from-db", lockAtMostFor = "10s", lockAtLeastFor = "1s")
    public void reconcileFromDatabase() {
        LocalDateTime overdueSince = LocalDateTime.now().minus(reconcileGrace);
        List<WebhookEvent> due = webhookEventRepository
                .findByStatusInAndNextRetryAtBefore(
                        List.of(WebhookEventStatus.PENDING, WebhookEventStatus.FAILED), overdueSince);

        for (WebhookEvent event: due) {
            retryQueue.enqueueIfAbsent(event.getId(), event.getNextRetryAt());
        }
    }

}






















