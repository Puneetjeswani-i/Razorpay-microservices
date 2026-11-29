package com.puneetjeswani.razorpay.payment_service.statemachine;

import com.puneetjeswani.razorpay.common_lib.enums.PaymentEvent;
import com.puneetjeswani.razorpay.common_lib.enums.PaymentStatus;
import com.puneetjeswani.razorpay.common_lib.exception.InvalidStateTransitionException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentStateMachineTest {

    private final PaymentStateMachine stateMachine = new PaymentStateMachine();

    @Test
    void movesThroughAuthorizationAndCapture() {
        PaymentStatus status = stateMachine.transition(PaymentStatus.CREATED, PaymentEvent.AUTHORIZE_ATTEMPT);
        status = stateMachine.transition(status, PaymentEvent.AUTHORIZE_SUCCESS);
        status = stateMachine.transition(status, PaymentEvent.CAPTURE_REQUEST);
        status = stateMachine.transition(status, PaymentEvent.CAPTURE_SUCCESS);

        assertEquals(PaymentStatus.CAPTURED, status);
    }

    @Test
    void returnsToAuthorizedWhenCaptureFails() {
        assertEquals(PaymentStatus.AUTHORIZED,
                stateMachine.transition(PaymentStatus.CAPTURING, PaymentEvent.CAPTURE_FAIL));
    }

    @Test
    void rejectsCaptureBeforeAuthorization() {
        assertThrows(InvalidStateTransitionException.class,
                () -> stateMachine.transition(PaymentStatus.CREATED, PaymentEvent.CAPTURE_REQUEST));
    }
}
