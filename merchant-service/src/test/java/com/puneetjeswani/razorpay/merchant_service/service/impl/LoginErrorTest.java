package com.puneetjeswani.razorpay.merchant_service.service.impl;

import com.puneetjeswani.razorpay.common_lib.exception.BusinessRuleViolationException;
import com.puneetjeswani.razorpay.merchant_service.dto.request.LoginRequest;
import com.puneetjeswani.razorpay.merchant_service.entity.AppUser;
import com.puneetjeswani.razorpay.merchant_service.mapper.MerchantMapper;
import com.puneetjeswani.razorpay.merchant_service.repository.AppUserRepository;
import com.puneetjeswani.razorpay.merchant_service.repository.MerchantRepository;
import com.puneetjeswani.razorpay.merchant_service.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LoginErrorTest {

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final AuthServiceImpl service = new AuthServiceImpl(users, mock(MerchantRepository.class),
            mock(MerchantMapper.class), encoder, mock(JwtUtil.class));

    @Test
    void unknownEmailAndWrongPasswordGiveTheSameError() {
        AppUser known = AppUser.builder().email("known@example.com").passwordHash(encoder.encode("right-password")).build();
        when(users.findByEmail("known@example.com")).thenReturn(Optional.of(known));
        when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        BusinessRuleViolationException wrongPassword = assertThrows(BusinessRuleViolationException.class,
                () -> service.login(new LoginRequest("known@example.com", "wrong-password")));
        BusinessRuleViolationException unknownEmail = assertThrows(BusinessRuleViolationException.class,
                () -> service.login(new LoginRequest("nobody@example.com", "wrong-password")));

        assertEquals("INVALID_CREDENTIALS", unknownEmail.getErrorCode());
        assertEquals(wrongPassword.getErrorCode(), unknownEmail.getErrorCode());
        assertEquals(wrongPassword.getMessage(), unknownEmail.getMessage());
    }
}
