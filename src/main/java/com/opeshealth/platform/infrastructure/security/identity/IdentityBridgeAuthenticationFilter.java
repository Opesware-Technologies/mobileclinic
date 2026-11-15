package com.opeshealth.platform.infrastructure.security.identity;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.identity.IdentityBridge;
import com.opeshealth.platform.application.identity.IdentityException;
import com.opeshealth.platform.domain.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bearer authentication through the configured {@link IdentityBridge} (providers firebase and exchange). The tenant context is built
 * ONLY from what the bridge returns: no header, parameter or body is read. A request without a bearer passes through unauthenticated
 * and is refused by the chain's {@code anyRequest().authenticated()}; a request WITH a bearer is judged by that bearer alone.
 * Failures answer one fixed body per status; the reason goes to the log as an enum name (never the token or a claim).
 * Not a Spring bean on purpose (a Filter bean would also be registered as a servlet filter); SecurityConfig adds it to the chain.
 */
public class IdentityBridgeAuthenticationFilter extends OncePerRequestFilter {
    private static final Logger LOG = LoggerFactory.getLogger(IdentityBridgeAuthenticationFilter.class);
    private static final String TYPE = "https://opeshealth.example/problems/";
    private static final String BEARER = "Bearer ";
    private final IdentityBridge bridge;

    public IdentityBridgeAuthenticationFilter(IdentityBridge bridge) { this.bridge = bridge; }

    /** The one route a suspended user may still call: delivering work that was queued offline (docs/OFFLINE_AUTH_PROTOCOL.md). */
    public static final String OFFLINE_PUSH_PATH = "/api/v1/sync/push";
    /** Set on an accepted push of a suspended user so that the device can warn the person. */
    public static final String ACCOUNT_STATUS_HEADER = "X-Opes-Account-Status";

    /** Exact match on method and path: no prefix, no suffix, no matrix parameter. */
    static boolean isOfflinePush(HttpServletRequest req) {
        String ctxPath = req.getContextPath() == null ? "" : req.getContextPath();
        String uri = req.getRequestURI();
        return "POST".equals(req.getMethod()) && uri != null && uri.startsWith(ctxPath) && OFFLINE_PUSH_PATH.equals(uri.substring(ctxPath.length()));
    }

    /** Authentication of a bridged caller: role authorities only, never the token. */
    public static final class BridgedAuthenticationToken extends AbstractAuthenticationToken {
        private final String principal;

        BridgedAuthenticationToken(String principal, List<GrantedAuthority> authorities) {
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
        if (h == null || !h.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            chain.doFilter(req, res);
            return;
        }
        TenantContext ctx;
        String token = h.substring(BEARER.length()).trim();
        try {
            try {
                ctx = bridge.authenticate(token);
            } catch (IdentityException e) {
                // Owner decision (D247 amended): a suspended user's queued offline work is still accepted, on the sync push route ONLY.
                if (e.reason() != IdentityException.Reason.USER_INACTIVE || !isOfflinePush(req)) throw e;
                ctx = bridge.authenticateForOfflinePush(token);
                res.setHeader(ACCOUNT_STATUS_HEADER, "suspended"); // the device shows the warning
                LOG.warn("offline sync push accepted from a suspended user (tenant {}, actor {})", ctx.tenantId(), ctx.actorId());
            }
        } catch (IdentityException e) {
            LOG.info("identity bridge ({}) refused a request: {}", bridge.provider(), e.reason());
            if (e.kind() == IdentityException.Kind.FORBIDDEN) writeForbidden(res);
            else writeUnauthenticated(res);
            return;
        } catch (RuntimeException e) {
            // Anything unexpected (database down, ...) is a refusal, never a pass-through.
            LOG.warn("identity bridge ({}) failed: {}", bridge.provider(), e.getClass().getSimpleName());
            writeUnauthenticated(res);
            return;
        }
        List<GrantedAuthority> auth = new ArrayList<>();
        for (String r : ctx.roles()) auth.add(new SimpleGrantedAuthority("ROLE_" + r));
        SecurityContextHolder.getContext().setAuthentication(new BridgedAuthenticationToken(ctx.actorId(), auth));
        TenantContextHolder.set(ctx);
        try {
            chain.doFilter(req, res);
        } finally {
            TenantContextHolder.clear();
            SecurityContextHolder.clearContext();
        }
    }

    public static void writeUnauthenticated(HttpServletResponse res) throws IOException {
        res.setHeader("WWW-Authenticate", "Bearer");
        problem(res, 401, "UNAUTHENTICATED", "invalid or expired token", "unauthenticated");
    }

    public static void writeForbidden(HttpServletResponse res) throws IOException { problem(res, 403, "FORBIDDEN", "this account has no access", "forbidden"); }

    private static void problem(HttpServletResponse res, int status, String title, String detail, String type) throws IOException {
        res.setStatus(status);
        res.setContentType("application/problem+json");
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // Fixed strings and integers only: nothing from the request is echoed.
        res.getWriter().write("{\"type\":\"" + TYPE + type + "\",\"title\":\"" + title + "\",\"status\":" + status + ",\"detail\":\"" + detail + "\"}");
    }
}
