package com.opeshealth.platform.infrastructure.security;

import com.opeshealth.platform.application.ApiKeyGateway;
import com.opeshealth.platform.application.ApiKeyGateway.Decision;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.ApiKeyTokens;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Accepts {@code Authorization: ApiKey opk_...} next to (and independent of) the bearer/Keycloak path: a request without that
 * scheme passes through untouched, so JWT handling is unchanged. A request that presents an ApiKey is judged by the key alone and
 * never falls back to anything else. The tenant context is built from the key's own stored tenant, never from headers.
 * Not a Spring bean on purpose (a Filter bean would also be registered as a servlet filter); SecurityConfig adds it to the chain.
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {
    private static final String TYPE = "https://opeshealth.example/problems/";
    private final ApiKeyGateway gateway;
    private final com.opeshealth.platform.application.OpesMetrics metrics;

    public ApiKeyAuthenticationFilter(ApiKeyGateway gateway) { this(gateway, com.opeshealth.platform.application.OpesMetrics.NOOP); }

    /** With metrics (D270): refusals counted by reason enum only (never the key, tenant or path). */
    public ApiKeyAuthenticationFilter(ApiKeyGateway gateway, com.opeshealth.platform.application.OpesMetrics metrics) {
        this.gateway = gateway;
        this.metrics = metrics == null ? com.opeshealth.platform.application.OpesMetrics.NOOP : metrics;
    }

    /** Authentication carrying scopes as authorities only; no ROLE_ authority, and never the key itself. */
    static final class ApiKeyAuthenticationToken extends AbstractAuthenticationToken {
        private final String principal;

        ApiKeyAuthenticationToken(String principal, List<GrantedAuthority> authorities) {
            super(authorities);
            this.principal = principal;
            setAuthenticated(true);
        }

        @Override public Object getCredentials() { return null; }
        @Override public Object getPrincipal() { return principal; }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String h = req.getHeader("Authorization");
        String prefix = ApiKeyTokens.SCHEME + " ";
        if (h == null || !h.regionMatches(true, 0, prefix, 0, prefix.length())) {
            chain.doFilter(req, res);
            return;
        }
        Decision d = gateway.admit(h.substring(prefix.length()).trim(), req.getMethod(), req.getRequestURI());
        switch (d.status()) {
            case UNAUTHENTICATED -> {
                metrics.apiKeyFailure(com.opeshealth.platform.application.OpesMetrics.ApiKeyFailure.UNAUTHENTICATED);
                res.setHeader("WWW-Authenticate", ApiKeyTokens.SCHEME);
                problem(res, 401, "UNAUTHENTICATED", "invalid or expired API key", "unauthenticated");
            }
            case FORBIDDEN -> {
                metrics.apiKeyFailure(com.opeshealth.platform.application.OpesMetrics.ApiKeyFailure.FORBIDDEN);
                problem(res, 403, "FORBIDDEN", "the API key does not carry the scope for this operation", "forbidden");
            }
            case RATE_LIMITED -> {
                metrics.apiKeyFailure(com.opeshealth.platform.application.OpesMetrics.ApiKeyFailure.RATE_LIMITED);
                res.setHeader("Retry-After", Long.toString(d.retryAfterSeconds()));
                problem(res, 429, "RATE_LIMITED", "rate limit exceeded; retry after " + d.retryAfterSeconds() + " seconds", "rate-limited");
            }
            case ALLOWED -> proceed(d, req, res, chain);
        }
    }

    private void proceed(Decision d, HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        List<GrantedAuthority> auth = new ArrayList<>();
        d.key().scopes().forEach((p, a) -> auth.add(new SimpleGrantedAuthority("SCOPE_" + p + ":" + a.db())));
        SecurityContextHolder.getContext().setAuthentication(new ApiKeyAuthenticationToken(d.context().actorId(), auth));
        TenantContextHolder.set(d.context());
        int status = 500;
        try {
            chain.doFilter(req, res);
            status = res.getStatus();
        } finally {
            gateway.completed(d, req.getMethod(), status);
            TenantContextHolder.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private static void problem(HttpServletResponse res, int status, String title, String detail, String type) throws IOException {
        res.setStatus(status);
        res.setContentType("application/problem+json");
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // Fixed strings and integers only: nothing from the request is echoed.
        res.getWriter().write("{\"type\":\"" + TYPE + type + "\",\"title\":\"" + title + "\",\"status\":" + status + ",\"detail\":\"" + detail + "\"}");
    }
}
