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
    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        try {
            Authentication a = SecurityContextHolder.getContext().getAuthentication();
            if (a instanceof JwtAuthenticationToken t) {
                try {
                    TenantContextHolder.set(KeycloakJwtConverter.toContext(t.getToken()));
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
