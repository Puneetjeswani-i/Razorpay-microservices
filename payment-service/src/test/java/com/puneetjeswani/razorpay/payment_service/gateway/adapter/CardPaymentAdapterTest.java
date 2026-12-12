package com.puneetjeswani.razorpay.payment_service.gateway.adapter;

import com.puneetjeswani.razorpay.common_lib.dto.PaymentProcessorResponse;
import com.puneetjeswani.razorpay.common_lib.dto.VaultChargeRequest;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentMethod;
import com.puneetjeswani.razorpay.payment_service.client.VaultServiceClient;
import com.puneetjeswani.razorpay.payment_service.gateway.dto.PaymentRequest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CardPaymentAdapterTest {

    @Test
    void sendsThePayingMerchantToTheVault() {
        UUID merchantId = UUID.randomUUID();
        VaultServiceClient vault = mock(VaultServiceClient.class);
        when(vault.charge(any())).thenReturn(new PaymentProcessorResponse.Pending("REF"));

        new CardPaymentAdapter(vault).initiate(new PaymentRequest(UUID.randomUUID(), UUID.randomUUID(),
                merchantId, Money.inr(50000), PaymentMethod.CARD, Map.of("token", "tok_abc")));

        ArgumentCaptor<VaultChargeRequest> sent = ArgumentCaptor.forClass(VaultChargeRequest.class);
        verify(vault).charge(sent.capture());
        assertEquals(merchantId, sent.getValue().merchantId());
        assertEquals("tok_abc", sent.getValue().token());
    }
}
