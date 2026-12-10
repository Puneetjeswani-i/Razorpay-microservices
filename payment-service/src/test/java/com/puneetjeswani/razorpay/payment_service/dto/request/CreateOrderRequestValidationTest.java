package com.puneetjeswani.razorpay.payment_service.dto.request;

import com.puneetjeswani.razorpay.common_lib.entity.Money;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CreateOrderRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private static CreateOrderRequest orderOf(Money amount) {
        return new CreateOrderRequest(amount, "rcpt_1", null, null, null);
    }

    @ParameterizedTest
    @ValueSource(ints = {-500, -1, 0, 1, 99})
    void zeroNegativeAndTooSmallAmountsAreRejected(int units) {
        Set<ConstraintViolation<CreateOrderRequest>> violations = validator.validate(orderOf(Money.inr(units)));

        assertThat(violations).hasSize(1);
        ConstraintViolation<CreateOrderRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("amountValid");
        assertThat(violation.getMessage()).isEqualTo("Amount must be at least 100 paise (Rs 1.00)");
    }

    @ParameterizedTest
    @ValueSource(ints = {100, 49_900, Integer.MAX_VALUE})
    void amountsOfOneRupeeOrMoreAreAccepted(int units) {
        assertThat(validator.validate(orderOf(Money.inr(units)))).isEmpty();
    }

    @Test
    void missingAmountGivesOnlyTheRequiredMessage() {
        Set<ConstraintViolation<CreateOrderRequest>> violations = validator.validate(orderOf(null));

        assertThat(violations).hasSize(1);
        assertThat(violations.iterator().next().getMessage()).isEqualTo("Amount is required");
    }
}
