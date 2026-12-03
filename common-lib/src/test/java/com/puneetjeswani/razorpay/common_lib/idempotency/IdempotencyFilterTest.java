package com.puneetjeswani.razorpay.common_lib.idempotency;

import com.puneetjeswani.razorpay.common_lib.context.MerchantContext;
import com.puneetjeswani.razorpay.common_lib.exception.IdempotencyConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IdempotencyFilterTest {

    @Test
    void reportsConflictOnceForMalformedStoredResponse() {
        MerchantContext merchantContext = new MerchantContext();
        merchantContext.setMerchantId(UUID.randomUUID());
        IdempotencyStore store = mock(IdempotencyStore.class);
        when(store.get(anyString())).thenReturn(Optional.of("no-separator"));
        HandlerExceptionResolver resolver = mock(HandlerExceptionResolver.class);
        IdempotencyFilter filter = new IdempotencyFilter(merchantContext, store, resolver);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/orders");
        request.addHeader("X-Idempotency-Key", "abc");

        assertDoesNotThrow(() -> filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain()));
        verify(resolver).resolveException(eq(request), any(), isNull(), any(IdempotencyConflictException.class));
    }
}
