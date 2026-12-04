package com.puneetjeswani.razorpay.operations_service.outbox;

import com.puneetjeswani.razorpay.common_lib.enums.EventAggregateType;
import com.puneetjeswani.razorpay.common_lib.enums.OutboxStatus;
import com.puneetjeswani.razorpay.operations_service.entity.OutboxEvent;
import com.puneetjeswani.razorpay.operations_service.repository.OutboxEventRepository;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class OutboxResultHandlerTest {

    private final OutboxResultHandler handler = new OutboxResultHandler(mock(OutboxEventRepository.class));

    @Test
    void nullErrorMessageIsCountedAsAnAttempt() {
        OutboxEvent event = event();

        handler.handleEventFailed(event, null);

        assertEquals(1, event.getAttempts());
        assertEquals("unknown error", event.getLastError());
        assertEquals(OutboxStatus.PENDING, event.getStatus());
    }

    @Test
    void eventIsMarkedFailedAfterThreeAttempts() {
        OutboxEvent event = event();

        handler.handleEventFailed(event, "TimeoutException");
        handler.handleEventFailed(event, "TimeoutException");
        handler.handleEventFailed(event, "TimeoutException");

        assertEquals(3, event.getAttempts());
        assertEquals(OutboxStatus.FAILED, event.getStatus());
    }

    @Test
    void longErrorIsCutTo1000Characters() {
        OutboxEvent event = event();

        handler.handleEventFailed(event, "x".repeat(1500));

        assertEquals(1000, event.getLastError().length());
    }

    private static OutboxEvent event() {
        return OutboxEvent.builder()
                .id(UUID.randomUUID())
                .aggregateType(EventAggregateType.PAYMENT)
                .aggregateId(UUID.randomUUID())
                .eventType("PAYMENT_STATUS_CHANGED")
                .payload(Map.of("merchantId", "merchant-a"))
                .build();
    }
}
