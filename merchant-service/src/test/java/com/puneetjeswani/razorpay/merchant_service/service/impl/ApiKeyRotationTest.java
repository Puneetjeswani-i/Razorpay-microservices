package com.puneetjeswani.razorpay.merchant_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.cache.ApiKeyCache;
import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.merchant_service.entity.ApiKey;
import com.puneetjeswani.razorpay.merchant_service.entity.Merchant;
import com.puneetjeswani.razorpay.merchant_service.mapper.ApiKeyMapper;
import com.puneetjeswani.razorpay.merchant_service.repository.ApiKeyRepository;
import com.puneetjeswani.razorpay.merchant_service.repository.MerchantRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ApiKeyRotationTest {

    @Test
    void rotatingARevokedKeyIsABusinessRuleError() {
        UUID merchantId = UUID.randomUUID();
        UUID keyId = UUID.randomUUID();
        Merchant merchant = mock(Merchant.class);
        when(merchant.getId()).thenReturn(merchantId);
        ApiKey revoked = ApiKey.builder().merchant(merchant).build();
        revoked.setEnabled(false);
        ApiKeyRepository repository = mock(ApiKeyRepository.class);
        when(repository.findById(keyId)).thenReturn(Optional.of(revoked));
        ApiKeyServiceImpl service = new ApiKeyServiceImpl(
                mock(MerchantRepository.class), repository, mock(ApiKeyMapper.class), mock(ApiKeyCache.class));

        BusinessRuleViolationException error = assertThrows(BusinessRuleViolationException.class,
                () -> service.rotate(merchantId, keyId));

        assertEquals("API_KEY_REVOKED", error.getErrorCode());
        verify(repository, never()).save(any());
    }
}
