package com.puneetjeswani.razorpay.merchant_service.dto.request;

import com.puneetjeswani.razorpay.common_lib.enums.Environment;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CreateApiKeyRequestValidationTest {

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

    @Test
    void missingEnvironmentIsRejected() {
        Set<ConstraintViolation<CreateApiKeyRequest>> violations =
                validator.validate(new CreateApiKeyRequest(null));

        assertThat(violations).hasSize(1);
        ConstraintViolation<CreateApiKeyRequest> violation = violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("environment");
        assertThat(violation.getMessage()).isEqualTo("Environment is required");
    }

    @Test
    void testAndLiveEnvironmentsAreAccepted() {
        assertThat(validator.validate(new CreateApiKeyRequest(Environment.TEST))).isEmpty();
        assertThat(validator.validate(new CreateApiKeyRequest(Environment.LIVE))).isEmpty();
    }
}
