package com.puneetjeswani.razorpay.merchant_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.enums.MerchantStatus;
import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.common_lib.exception.ResourceNotFoundException;
import com.puneetjeswani.razorpay.merchant_service.entity.Merchant;
import com.puneetjeswani.razorpay.merchant_service.repository.MerchantRepository;
import com.puneetjeswani.razorpay.merchant_service.repository.WebhookConfigRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.encrypt.BytesEncryptor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MerchantActivationTest {

    private final UUID merchantId = UUID.randomUUID();
    private MerchantRepository merchantRepository;
    private MerchantLookupServiceImpl service;

    @BeforeEach
    void setUp() {
        merchantRepository = mock(MerchantRepository.class);
        service = new MerchantLookupServiceImpl(merchantRepository,
                mock(WebhookConfigRepository.class), mock(BytesEncryptor.class));
    }

    private Merchant merchantWithStatus(MerchantStatus status) {
        Merchant merchant = new Merchant();
        merchant.setId(merchantId);
        merchant.setStatus(status);
        when(merchantRepository.findById(merchantId)).thenReturn(Optional.of(merchant));
        return merchant;
    }

    @Test
    void pendingKycMerchantBecomesActiveAndIsPickedForSettlement() {
        Merchant merchant = merchantWithStatus(MerchantStatus.PENDING_KYC);

        service.activateMerchant(merchantId);

        assertThat(merchant.getStatus()).isEqualTo(MerchantStatus.ACTIVE);
        verify(merchantRepository).save(merchant);

        when(merchantRepository.findByStatus(MerchantStatus.ACTIVE)).thenReturn(List.of(merchant));
        assertThat(service.listActiveMerchantIds()).containsExactly(merchantId);
    }

    @Test
    void activatingAnActiveMerchantChangesNothing() {
        Merchant merchant = merchantWithStatus(MerchantStatus.ACTIVE);

        service.activateMerchant(merchantId);

        assertThat(merchant.getStatus()).isEqualTo(MerchantStatus.ACTIVE);
        verify(merchantRepository, never()).save(any());
    }

    @Test
    void suspendedMerchantCannotBeActivated() {
        Merchant merchant = merchantWithStatus(MerchantStatus.SUSPENDED);

        assertThatThrownBy(() -> service.activateMerchant(merchantId))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("SUSPENDED");
        assertThat(merchant.getStatus()).isEqualTo(MerchantStatus.SUSPENDED);
        verify(merchantRepository, never()).save(any());
    }

    @Test
    void unknownMerchantGivesNotFound() {
        when(merchantRepository.findById(merchantId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.activateMerchant(merchantId))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
