package com.puneetjeswani.razorpay.vault_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.dto.PaymentProcessorResponse;
import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.common_lib.exception.ResourceNotFoundException;
import com.puneetjeswani.razorpay.vault_service.dto.request.TokenizeRequest;
import com.puneetjeswani.razorpay.vault_service.entity.CardToken;
import com.puneetjeswani.razorpay.vault_service.entity.VaultCard;
import com.puneetjeswani.razorpay.vault_service.processor.CardPaymentProcessor;
import com.puneetjeswani.razorpay.vault_service.repository.CardTokenRepository;
import com.puneetjeswani.razorpay.vault_service.repository.VaultCardRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.encrypt.BytesEncryptor;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VaultServiceImplTest {

    private final UUID owner = UUID.randomUUID();
    private final UUID otherMerchant = UUID.randomUUID();

    private CardPaymentProcessor processor;
    private VaultServiceImpl vaultService;
    private String token;

    @BeforeEach
    void tokenizeCardForOwner() {
        CardTokenRepository tokens = mock(CardTokenRepository.class);
        VaultCardRepository cards = mock(VaultCardRepository.class);
        BytesEncryptor dekEncrypter = mock(BytesEncryptor.class);
        processor = mock(CardPaymentProcessor.class);
        when(cards.save(any(VaultCard.class))).thenAnswer(call -> call.getArgument(0));
        when(dekEncrypter.encrypt(any())).thenAnswer(call -> call.getArgument(0));
        when(dekEncrypter.decrypt(any())).thenAnswer(call -> call.getArgument(0));

        vaultService = new VaultServiceImpl(tokens, cards, dekEncrypter, processor);
        token = vaultService.tokenize(
                new TokenizeRequest("4111111111111111", "123", 12, 2099, null, "Test User"), owner).token();

        ArgumentCaptor<CardToken> saved = ArgumentCaptor.forClass(CardToken.class);
        verify(tokens).save(saved.capture());
        CardToken cardToken = saved.getValue();
        // Only the merchant stored on the token can find it, as in the database query.
        when(tokens.findByTokenAndMerchantAndRevokedAtIsNull(cardToken.getToken(), cardToken.getMerchant()))
                .thenReturn(Optional.of(cardToken));
    }

    @Test
    void ownerCanChargeItsToken() {
        when(processor.charge(any())).thenReturn(
                CompletableFuture.completedFuture(new PaymentProcessorResponse.Pending("REF")));

        PaymentProcessorResponse response = charge(owner, token);

        assertEquals("REF", assertInstanceOf(PaymentProcessorResponse.Pending.class, response).processorReference());
    }

    @Test
    void anotherMerchantCannotChargeTheToken() {
        assertThrows(ResourceNotFoundException.class, () -> charge(otherMerchant, token));

        verifyNoInteractions(processor);
    }

    @Test
    void missingMerchantCannotChargeTheToken() {
        assertThrows(ResourceNotFoundException.class, () -> charge(null, token));

        verifyNoInteractions(processor);
    }

    private PaymentProcessorResponse charge(UUID merchantId, String cardToken) {
        return vaultService.charge(UUID.randomUUID(), merchantId, cardToken, Money.inr(50000), Map.of());
    }
}
