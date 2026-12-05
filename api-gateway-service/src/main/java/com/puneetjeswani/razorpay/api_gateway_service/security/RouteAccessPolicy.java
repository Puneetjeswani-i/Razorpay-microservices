package com.puneetjeswani.razorpay.api_gateway_service.security;

import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

import java.util.List;
import java.util.Set;

/**
 * Decides which kind of credential a route accepts and which roles may change data.
 * Dashboard routes (/v1/merchants/**) need a JWT login; payment API routes need an API key.
 */
@Component
public class RouteAccessPolicy {

    public enum Credential { JWT, API_KEY }

    private static final List<String> JWT_ROUTES = List.of("/v1/merchants/**");
    private static final List<String> API_KEY_ROUTES = List.of("/v1/orders/**", "/v1/payments/**", "/v1/vault/**");
    private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    private static final Set<String> MANAGER_ROLES = Set.of("OWNER", "ADMIN");

    private final AntPathMatcher matcher = new AntPathMatcher();

    /** The credential a path needs, or null when any valid credential is fine. */
    public Credential requiredCredential(String path) {
        if (matchesAny(JWT_ROUTES, path)) return Credential.JWT;
        if (matchesAny(API_KEY_ROUTES, path)) return Credential.API_KEY;
        return null;
    }

    /** Only OWNER and ADMIN users may change merchant settings such as API keys and webhooks. */
    public boolean isRoleAllowed(String method, String path, String role) {
        if (!matchesAny(JWT_ROUTES, path) || READ_METHODS.contains(method)) {
            return true;
        }
        return role != null && MANAGER_ROLES.contains(role);
    }

    private boolean matchesAny(List<String> patterns, String path) {
        return patterns.stream().anyMatch(p -> matcher.match(p, path));
    }
}
