package com.puneetjeswani.razorpay.merchant_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.enums.MerchantStatus;
import com.puneetjeswani.razorpay.common_lib.enums.UserRole;
import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.common_lib.exception.DuplicateResourceException;
import com.puneetjeswani.razorpay.merchant_service.dto.request.LoginRequest;
import com.puneetjeswani.razorpay.merchant_service.dto.request.MerchantSignupRequest;
import com.puneetjeswani.razorpay.merchant_service.dto.response.LoginResponse;
import com.puneetjeswani.razorpay.merchant_service.dto.response.MerchantResponse;
import com.puneetjeswani.razorpay.merchant_service.entity.AppUser;
import com.puneetjeswani.razorpay.merchant_service.entity.Merchant;
import com.puneetjeswani.razorpay.merchant_service.mapper.MerchantMapper;
import com.puneetjeswani.razorpay.merchant_service.repository.AppUserRepository;
import com.puneetjeswani.razorpay.merchant_service.repository.MerchantRepository;
import com.puneetjeswani.razorpay.merchant_service.security.JwtUtil;
import com.puneetjeswani.razorpay.merchant_service.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthServiceImpl implements AuthService {

    private final AppUserRepository appUserRepository;
    private final MerchantRepository merchantRepository;
    private final MerchantMapper merchantMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    private volatile String dummyPasswordHash;

    private String dummyPasswordHash() {
        if (dummyPasswordHash == null) {
            dummyPasswordHash = passwordEncoder.encode("dummy-password-for-unknown-users");
        }
        return dummyPasswordHash;
    }

    @Override
    @Transactional
    public MerchantResponse signup(MerchantSignupRequest request) {
        if (merchantRepository.existsByEmail(request.email())) {
            throw new DuplicateResourceException("DUPLICATE_MERCHANT_EMAIL",
                    "Merchant with email already exists: " + request.email());
        }

        Merchant merchant = merchantMapper.toEntityFromSignUpRequest(request);
        merchant.setStatus(MerchantStatus.PENDING_KYC);

        merchant = merchantRepository.save(merchant);

        AppUser appUser = AppUser.builder()
                .email(request.email())
                .merchant(merchant)
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(UserRole.OWNER)
                .build();
        appUserRepository.save(appUser);

        return merchantMapper.toResponse(merchant);
    }

    @Override
    public LoginResponse login(LoginRequest request) {

        AppUser appUser = appUserRepository.findByEmail(request.email()).orElse(null);

        // Same error, and a password check either way, so the response does not show whether the email exists.
        String hash = appUser != null ? appUser.getPasswordHash() : dummyPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if (appUser == null || !passwordMatches) {
            throw new BusinessRuleViolationException("INVALID_CREDENTIALS", "Invalid email or password");
        }

        String token = jwtUtil.generateAccessToken(request.email(), appUser.getMerchant().getId(), appUser.getRole().toString());

        return new LoginResponse(token);
    }
}















