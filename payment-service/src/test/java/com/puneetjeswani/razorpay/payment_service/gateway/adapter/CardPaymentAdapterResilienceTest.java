package com.puneetjeswani.razorpay.payment_service.gateway.adapter;

import com.puneetjeswani.razorpay.common_lib.dto.PaymentProcessorResponse;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentMethod;
import com.puneetjeswani.razorpay.payment_service.client.VaultServiceClient;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentRequest;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentResult;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.springboot3.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot3.retry.autoconfigure.RetryAutoConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Runs the adapter behind the real circuit breaker and retry, with the same limits as config-repo.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        classes = CardPaymentAdapterResilienceTest.TestConfig.class,
        properties = {
                // Skips application.yml, which needs a running config server.
                "spring.config.name=no-config-file",
                "spring.cloud.config.enabled=false",
                "resilience4j.circuitbreaker.instances.vault-service.sliding-window-size=10",
                "resilience4j.circuitbreaker.instances.vault-service.minimum-number-of-calls=10",
                "resilience4j.circuitbreaker.instances.vault-service.failure-rate-threshold=50",
                "resilience4j.retry.instances.vault-service.max-attempts=2",
                "resilience4j.retry.instances.vault-service.wait-duration=10ms"
        })
class CardPaymentAdapterResilienceTest {

    @Configuration
    @EnableAspectJAutoProxy(proxyTargetClass = true) // what Spring Boot uses by default
    @Import(CardPaymentAdapter.class)
    @ImportAutoConfiguration({CircuitBreakerAutoConfiguration.class, RetryAutoConfiguration.class})
    static class TestConfig {
    }

    @MockitoBean
    private VaultServiceClient vault;

    @Autowired
    private CardPaymentAdapter adapter;

    @Autowired
    private CircuitBreakerRegistry breakers;

    private CircuitBreaker breaker;

    @BeforeEach
    void resetBreaker() {
        breaker = breakers.circuitBreaker("vault-service");
        breaker.reset();
    }

    @Test
    void unknownTokensAreNotRetriedAndDoNotBlockOtherCardPayments() {
        when(vault.charge(any())).thenThrow(notFound(
                "{\"errorCode\":\"CARDTOKEN_NOT_FOUND\",\"errorDescription\":\"CardToken not found: tok_bad\"}"));

        for (int i = 0; i < 20; i++) {
            assertInvalidToken(adapter.initiate(request("tok_bad")));
        }

        verify(vault, times(20)).charge(any());
        assertEquals(CircuitBreaker.State.CLOSED, breaker.getState());
        assertEquals(0, breaker.getMetrics().getNumberOfFailedCalls());

        doReturn(new PaymentProcessorResponse.Pending("REF")).when(vault).charge(any());
        assertEquals(new PaymentResult.Pending("REF"), adapter.initiate(request("tok_good")));
    }

    @Test
    void missingOrWrongTypeTokenFailsWithoutCallingTheVault() {
        for (Object token : new Object[]{null, "", " ", 12345}) {
            assertInvalidToken(adapter.initiate(request(token)));
        }
        assertInvalidToken(adapter.initiate(new PaymentRequest(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), Money.inr(50000), PaymentMethod.CARD, null)));

        verifyNoInteractions(vault);
        assertEquals(0, breaker.getMetrics().getNumberOfFailedCalls());
    }

    @Test
    void otherNotFoundErrorsAreStillRetriedAndOpenTheBreaker() {
        when(vault.charge(any())).thenThrow(notFound("{\"status\":404,\"path\":\"/internal/vault/charge\"}"));

        for (int i = 0; i < 10; i++) {
            assertThrows(Exception.class, () -> adapter.initiate(request("tok_abc")));
        }

        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());
        assertThrows(Exception.class, () -> adapter.initiate(request("tok_abc")));
        verify(vault, times(10)).charge(any());
    }

    private static void assertInvalidToken(PaymentResult result) {
        assertEquals("INVALID_CARD_TOKEN", assertInstanceOf(PaymentResult.Failure.class, result).errorCode());
    }

    private static PaymentRequest request(Object token) {
        Map<String, Object> details = new HashMap<>();
        details.put("token", token);
        return new PaymentRequest(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                Money.inr(50000), PaymentMethod.CARD, details);
    }

    private static FeignException.NotFound notFound(String body) {
        Request request = Request.create(Request.HttpMethod.POST, "/internal/vault/charge", Map.of(),
                null, StandardCharsets.UTF_8, new RequestTemplate());
        return new FeignException.NotFound("[404] during [POST]", request,
                body.getBytes(StandardCharsets.UTF_8), Map.of());
    }
}
