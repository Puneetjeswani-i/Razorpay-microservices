package com.puneetjeswani.razorpay.api_gateway_service.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GatewayAuthFilterAccessTest {

    private static final String MERCHANT_ID = "11111111-1111-1111-1111-111111111111";

    private JwtAuthHandler jwtAuthHandler;
    private ApiKeyAuthHandler apiKeyAuthHandler;
    private GatewayAuthFilter filter;

    @BeforeEach
    void setUp() {
        jwtAuthHandler = mock(JwtAuthHandler.class);
        apiKeyAuthHandler = mock(ApiKeyAuthHandler.class);
        SecurityRouteProperties props = new SecurityRouteProperties();
        props.setPublicRoutes(List.of("/v1/auth/**"));
        filter = new GatewayAuthFilter(jwtAuthHandler, apiKeyAuthHandler,
                new PublicRouteMatcher(props), new RouteAccessPolicy(), JsonMapper.builder().build());

        when(apiKeyAuthHandler.authenticate(anyString(), any())).thenReturn(Map.of(
                "X-Merchant-Id", MERCHANT_ID, "X-Environment", "TEST", "X-Key-Id", "rzp_test_abc"));
    }

    private void jwtWithRole(String role) {
        when(jwtAuthHandler.authenticate(anyString())).thenReturn(Map.of(
                "X-Merchant-Id", MERCHANT_ID, "X-User-Role", role));
    }

    private MockHttpServletResponse call(String method, String path, String authorization) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.addHeader("Authorization", authorization);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    void apiKeyCannotCreateOrRotateApiKeys() throws Exception {
        assertThat(call("POST", "/v1/merchants/api-keys", "Basic abc").getStatus()).isEqualTo(403);
        assertThat(call("POST", "/v1/merchants/api-keys/rzp_test_abc/rotate", "Basic abc").getStatus()).isEqualTo(403);
    }

    @Test
    void jwtCannotCallPaymentApis() throws Exception {
        jwtWithRole("OWNER");
        assertThat(call("POST", "/v1/orders", "Bearer token").getStatus()).isEqualTo(403);
        assertThat(call("POST", "/v1/payments", "Bearer token").getStatus()).isEqualTo(403);
        assertThat(call("POST", "/v1/vault/tokenize", "Bearer token").getStatus()).isEqualTo(403);
    }

    @Test
    void rightCredentialPassesThrough() throws Exception {
        jwtWithRole("OWNER");
        assertThat(call("POST", "/v1/merchants/api-keys", "Bearer token").getStatus()).isEqualTo(200);
        assertThat(call("POST", "/v1/orders", "Basic abc").getStatus()).isEqualTo(200);
    }

    @Test
    void teamRoleCanReadButNotChangeMerchantSettings() throws Exception {
        jwtWithRole("TEAM");
        assertThat(call("GET", "/v1/merchants/api-keys", "Bearer token").getStatus()).isEqualTo(200);
        assertThat(call("POST", "/v1/merchants/api-keys", "Bearer token").getStatus()).isEqualTo(403);
        assertThat(call("DELETE", "/v1/merchants/webhooks/5", "Bearer token").getStatus()).isEqualTo(403);
    }

    @Test
    void adminRoleCanChangeMerchantSettings() throws Exception {
        jwtWithRole("ADMIN");
        assertThat(call("PUT", "/v1/merchants/webhooks/5", "Bearer token").getStatus()).isEqualTo(200);
    }
}
