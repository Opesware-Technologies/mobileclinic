package com.opeshealth.platform.infrastructure.security;

import com.opeshealth.platform.application.TenantContextHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Builds TenantContext from the verified JWT only (never headers). Always cleared in finally. */
public class TenantContextFilter extends OncePerRequestFilter {
    private final java.util.function.Function<org.springframework.security.oauth2.jwt.Jwt, com.opeshealth.platform.domain.TenantContext> toContext;

    public TenantContextFilter() { this(KeycloakJwtConverter::toContext); }

    public TenantContextFilter(java.util.function.Function<org.springframework.security.oauth2.jwt.Jwt, com.opeshealth.platform.domain.TenantContext> toContext) { this.toContext = toContext; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        try {
            Authentication a = SecurityContextHolder.getContext().getAuthentication();
            if (a instanceof JwtAuthenticationToken t) {
                try {
                    TenantContextHolder.set(toContext.apply(t.getToken()));
                } catch (IllegalArgumentException e) {
                    res.sendError(HttpServletResponse.SC_FORBIDDEN, "Token has no tenant scope");
                    return;
                }
            }
            chain.doFilter(req, res);
        } finally {
            TenantContextHolder.clear();
        }
    }
}
