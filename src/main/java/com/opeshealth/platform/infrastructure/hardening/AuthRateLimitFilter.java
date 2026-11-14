package com.opeshealth.platform.infrastructure.hardening;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Throttles FAILED authentications (responses with status 401) per client address and per presented credential, before the security chain runs.
 * A throttled caller gets 429 problem+json with Retry-After and a body that is identical whichever limit fired and whether or not the user or tenant
 * exists (the filter never learns either: it sees only the status and a hash of the credential). Successful requests are never delayed.
 * Client address: the socket peer, or, behind a known number of trusted proxies, the Nth entry from the right of X-Forwarded-For.
 */
public class AuthRateLimitFilter extends OncePerRequestFilter {
    private final AuthFailureLimiter perAddress;
    private final AuthFailureLimiter perCredential;
    private final int trustedProxyHops;

    public AuthRateLimitFilter(AuthFailureLimiter perAddress, AuthFailureLimiter perCredential, int trustedProxyHops) {
        this.perAddress = perAddress;
        this.perCredential = perCredential;
        this.trustedProxyHops = Math.max(0, trustedProxyHops);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String ip = "ip:" + clientAddress(req);
        String cred = credentialKey(req);
        long wait = Math.max(perAddress.retryAfterSeconds(ip), cred == null ? 0 : perCredential.retryAfterSeconds(cred));
        if (wait > 0) {
            res.setHeader("Retry-After", Long.toString(wait));
            Object id = req.getAttribute(ErrorContainmentFilter.ATTRIBUTE);
            Problems.write(res, 429, "too-many-failed-authentications", "Too Many Requests",
                    "Too many failed authentication attempts. Try again later.", id == null ? null : id.toString());
            return;
        }
        chain.doFilter(req, res);
        if (res.getStatus() == HttpServletResponse.SC_UNAUTHORIZED) {
            perAddress.recordFailure(ip);
            if (cred != null) perCredential.recordFailure(cred);
        } else if (cred != null && res.getStatus() < 400) {
            perCredential.recordSuccess(cred);
        }
    }

    String clientAddress(HttpServletRequest req) {
        String peer = req.getRemoteAddr();
        if (trustedProxyHops == 0) return peer == null ? "unknown" : peer;
        String xff = req.getHeader("X-Forwarded-For");
        if (xff == null || xff.isBlank()) return peer == null ? "unknown" : peer;
        String[] parts = xff.split(",");
        int idx = parts.length - trustedProxyHops;
        String v = parts[Math.max(0, idx)].trim();
        return v.isEmpty() || v.length() > 64 ? (peer == null ? "unknown" : peer) : v;
    }

    /** SHA-256 of whatever credential the caller presented (never stored or logged in clear); null when there is none. */
    static String credentialKey(HttpServletRequest req) {
        String c = req.getHeader("Authorization");
        if (c == null || c.isBlank()) c = req.getHeader("X-Api-Key");
        if (c == null || c.isBlank()) return null;
        try {
            return "cred:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(c.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
