package com.puneetjeswani.razorpay.operations_service.outbox;

import com.puneetjeswani.razorpay.common_lib.config.KafkaProperties;
import com.puneetjeswani.razorpay.common_lib.enums.OutboxStatus;
import com.puneetjeswani.razorpay.operations_service.entity.OutboxEvent;
import com.puneetjeswani.razorpay.operations_service.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxPoller {

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final KafkaProperties kafkaProperties;
    private final OutboxResultHandler outboxResultHandler;

    @Scheduled(fixedDelay = 5000)
    @SchedulerLock(name = "operations-service-outbox-poller", lockAtMostFor = "1m", lockAtLeastFor = "1s")
    public void poll() {

        List<OutboxEvent> pendingEvents = outboxEventRepository
                .findByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING);

        for (OutboxEvent event : pendingEvents) {
            try {
                String topic = kafkaProperties.topicFor(event.getAggregateType());
                String key = extractMerchantId(event.getPayload());

                Map<String, Object> envelope = Map.of(
                        "eventType", event.getEventType(),
                        "aggregateType", event.getAggregateType().name(),
                        "aggregateId", event.getAggregateId().toString(),
                        "data", event.getPayload()
                );

                kafkaTemplate.send(topic, key, envelope)
                        .get(5, TimeUnit.SECONDS);

                outboxResultHandler.handleEventPublished(event);
            } catch (Exception e) {
                String reason = describe(e);
                log.error("Outbox event failed, eventId: {}, attempts: {}, reason: {}",
                        event.getId(), event.getAttempts(), reason);
                try {
                    outboxResultHandler.handleEventFailed(event, reason);
                } catch (Exception recordError) {
                    // One event that cannot be updated must not stop the rest of the batch.
                    log.error("Could not record outbox failure, eventId: {}", event.getId(), recordError);
                }
            }
        }

    }


    // A send timeout has no message, so name the exception. Kafka wraps send errors in
    // ExecutionException; report the real cause instead.
    private static String describe(Exception e) {
        Throwable cause = e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e;
        String name = cause.getClass().getSimpleName();
        return cause.getMessage() != null ? name + ": " + cause.getMessage() : name;
    }

    private String extractMerchantId(Map<String, Object> payload) {
        Object value = payload.get("merchantId");
        return value != null ? value.toString() : "unknown";
    }
}


























