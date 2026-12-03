package com.puneetjeswani.razorpay.common_lib.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SignerUtilTest {

    @Test
    void signsWithHmacSha256() {
        String signature = new SignerUtil().sign("The quick brown fox jumps over the lazy dog", "key");

        assertEquals("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8", signature);
    }
}
