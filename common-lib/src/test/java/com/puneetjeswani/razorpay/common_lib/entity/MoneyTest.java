package com.puneetjeswani.razorpay.common_lib.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MoneyTest {

    @Test
    void addsAndSubtractsSameCurrency() {
        assertEquals(Money.inr(150), Money.inr(100).add(Money.inr(50)));
        assertEquals(Money.inr(50), Money.inr(100).subtract(Money.inr(50)));
    }

    @Test
    void rejectsDifferentCurrencies() {
        Money dollars = Money.of(100, "USD");

        assertThrows(IllegalArgumentException.class, () -> Money.inr(100).add(dollars));
        assertThrows(IllegalArgumentException.class, () -> Money.inr(100).subtract(dollars));
    }
}
