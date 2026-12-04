package com.puneetjeswani.razorpay.operations_service.outbox;

import com.puneetjeswani.razorpay.common_lib.config.KafkaProperties;
import com.puneetjeswani.razorpay.common_lib.enums.EventAggregateType;
import com.puneetjeswani.razorpay.common_lib.enums.OutboxStatus;
import com.puneetjeswani.razorpay.operations_service.entity.OutboxEvent;
import com.puneetjeswani.razorpay.operations_service.repository.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxPollerTest {

    private OutboxEventRepository repository;
    private KafkaTemplate<String, Object> kafkaTemplate;
    private OutboxResultHandler resultHandler;
    private OutboxPoller poller;

    private final OutboxEvent failing = event("merchant-a");
    private final OutboxEvent working = event("merchant-b");

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        repository = mock(OutboxEventRepository.class);
        kafkaTemplate = mock(KafkaTemplate.class);
        resultHandler = mock(OutboxResultHandler.class);
        KafkaProperties kafkaProperties = mock(KafkaProperties.class);
        when(kafkaProperties.topicFor(any())).thenReturn("payments.events");
        poller = new OutboxPoller(repository, kafkaTemplate, kafkaProperties, resultHandler);

        when(repository.findByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING)).thenReturn(List.of(failing, working));
        // An exception without a message, like the TimeoutException a slow send throws.
        when(kafkaTemplate.send(anyString(), eq("merchant-a"), any())).thenThrow(new IllegalStateException());
        when(kafkaTemplate.send(anyString(), eq("merchant-b"), any())).thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    void failureWithoutMessageIsRecordedByExceptionName() {
        poller.poll();

        verify(resultHandler).handleEventFailed(failing, "IllegalStateException");
        verify(resultHandler).handleEventPublished(working);
    }

    @Test
    void laterEventsAreStillSentWhenRecordingAFailureBreaks() {
        doThrow(new RuntimeException("db down")).when(resultHandler).handleEventFailed(eq(failing), anyString());

        poller.poll();

        verify(resultHandler).handleEventPublished(working);
    }

    private static OutboxEvent event(String merchantId) {
        return OutboxEvent.builder()
                .id(UUID.randomUUID())
                .aggregateType(EventAggregateType.PAYMENT)
                .aggregateId(UUID.randomUUID())
                .eventType("PAYMENT_STATUS_CHANGED")
                .payload(Map.of("merchantId", merchantId))
                .build();
    }
}
