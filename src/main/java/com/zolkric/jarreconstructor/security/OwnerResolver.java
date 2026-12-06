package com.zolkric.jarreconstructor.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * POC identity: the caller id comes from the X-Owner-Id header. Only trust this behind an authenticating
 * gateway; replace with Spring Security (OIDC/JWT) before any shared deployment.
 */
@Component
public class OwnerResolver {
    public String resolve(HttpServletRequest request) {
        String h = request.getHeader("X-Owner-Id");
        if (h == null || h.isBlank()) return "anonymous";
        h = h.trim();
        return h.length() > 64 ? h.substring(0, 64) : h;
    }
}
