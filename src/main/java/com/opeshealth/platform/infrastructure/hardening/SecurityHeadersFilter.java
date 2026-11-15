package com.opeshealth.platform.infrastructure.hardening;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Conservative response headers for a JSON API: nosniff, frame denial, no referrer, a deny-everything CSP (an API serves no scripts or frames), HSTS when
 * enabled (production), and {@code Cache-Control: no-store} on API and authenticated responses so PHI is never kept by a browser or proxy cache.
 * Developer pages (swagger, H2 console) are exempt from the CSP and frame headers because they are off in production and break under them.
 */
public class SecurityHeadersFilter extends OncePerRequestFilter {
    public static final String CSP = "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'";
    public static final String HSTS = "max-age=31536000; includeSubDomains";
    private final boolean hsts;

    public SecurityHeadersFilter(boolean hsts) { this.hsts = hsts; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String path = req.getRequestURI();
        boolean devPage = path.startsWith("/swagger-ui") || path.startsWith("/v3/api-docs") || path.startsWith("/h2-console");
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("Referrer-Policy", "no-referrer");
        res.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        if (!devPage) {
            res.setHeader("X-Frame-Options", "DENY");
            res.setHeader("Content-Security-Policy", CSP);
        }
        if (hsts) res.setHeader("Strict-Transport-Security", HSTS);
        if (path.startsWith("/api/") || path.startsWith("/actuator") || req.getHeader("Authorization") != null) {
            res.setHeader("Cache-Control", "no-store");
            res.setHeader("Pragma", "no-cache");
        }
        chain.doFilter(req, res);
    }
}
