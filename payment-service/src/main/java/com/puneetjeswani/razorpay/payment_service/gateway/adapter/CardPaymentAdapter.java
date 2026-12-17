package com.puneetjeswani.razorpay.payment_service.gateway.adapter;

import com.puneetjeswani.razorpay.common_lib.dto.PaymentProcessorResponse;
import com.puneetjeswani.razorpay.common_lib.dto.VaultChargeRequest;
import com.puneetjeswani.razorpay.payment_service.client.VaultServiceClient;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.payment_service.gateway.PaymentAdapter;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentRequest;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentResult;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@RequiredArgsConstructor
@Component
public class CardPaymentAdapter implements PaymentAdapter {

    // Error code in the vault's 404 body for an unknown, revoked or someone else's token.
    private static final String VAULT_TOKEN_NOT_FOUND = "CARDTOKEN_NOT_FOUND";

    private final VaultServiceClient vaultServiceClient;

    @Override
    @CircuitBreaker(name = "vault-service")
    @Retry(name = "vault-service")
    public PaymentResult initiate(PaymentRequest request) {
        // A bad token is the caller's mistake, not a vault problem. Return it as a failed payment
        // instead of throwing, so it is not retried and does not open the circuit breaker.
        if (request.methodDetails() == null
                || !(request.methodDetails().get("token") instanceof String token) || token.isBlank()) {
            return invalidToken();
        }

        PaymentProcessorResponse response;
        try {
            response = vaultServiceClient.charge(
                    new VaultChargeRequest(request.paymentId(), request.merchantId(), token,
                            request.amount(), request.methodDetails())
            );
        } catch (FeignException.NotFound e) {
            // Any other 404 (such as a wrong vault URL) is a real fault and must still count.
            if (!e.contentUTF8().contains(VAULT_TOKEN_NOT_FOUND)) {
                throw e;
            }
            return invalidToken();
        }

        return switch (response) {
            case PaymentProcessorResponse.Success success -> new PaymentResult.Success(success.bankReference());
            case PaymentProcessorResponse.Failure failure -> new PaymentResult.Failure(failure.errorCode(), failure.errorDescription());
            case PaymentProcessorResponse.Pending pending -> new PaymentResult.Pending(pending.processorReference());
        };
    }

    @Override
    public PaymentResult capture(UUID paymentId) {
        return new PaymentResult.Success("CARD_REF");
    }

    @Override
    public PaymentResult refund(UUID paymentId, Money amount) {
        return new PaymentResult.Success("CARD_REFUND_REF");
    }

    private static PaymentResult invalidToken() {
        return new PaymentResult.Failure("INVALID_CARD_TOKEN", "Card token is missing or not valid");
    }
}
