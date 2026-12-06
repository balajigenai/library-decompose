package com.zolkric.jarreconstructor.security;

import com.zolkric.jarreconstructor.configuration.JarReconProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Fixed-window limiter for job creation, per caller. Single-instance only; use a gateway for multi-instance. */
@Component
@ConditionalOnExpression("'${jarrecon.mode}' != 'worker'")
public class RateLimitFilter extends OncePerRequestFilter {
    private final int limit;
    private final ConcurrentHashMap<String, long[]> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(JarReconProperties props) { this.limit = props.rateLimit().requestsPerMinute(); }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if ("POST".equals(req.getMethod()) && req.getRequestURI().equals("/api/v1/jobs")) {
            String owner = req.getHeader("X-Owner-Id");
            String key = owner != null && !owner.isBlank() ? owner : req.getRemoteAddr();
            long minute = System.currentTimeMillis() / 60_000;
            long[] w = windows.compute(key, (k, v) -> v == null || v[0] != minute ? new long[]{minute, 1} : new long[]{minute, v[1] + 1});
            if (w[1] > limit) {
                res.setStatus(429);
                res.setContentType("application/json");
                res.getWriter().write("{\"status\":429,\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests\"}");
                return;
            }
        }
        chain.doFilter(req, res);
    }
}
