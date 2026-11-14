package com.opeshealth.platform.infrastructure.hardening;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Outermost filter. (1) Gives every request a correlation id (an acceptable inbound {@code X-Correlation-Id} or a fresh UUID), echoed in the response
 * header and in the MDC. (2) Any exception that nothing else turned into a response becomes a generic 500 problem+json: no message, no stack, no SQL,
 * no class name reaches the client. The server log keeps the correlation id and the exception CLASSES only (messages may carry bind values, i.e. PHI).
 */
public class ErrorContainmentFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Correlation-Id";
    public static final String ATTRIBUTE = ErrorContainmentFilter.class.getName() + ".id";
    private static final Pattern ACCEPTABLE = Pattern.compile("[A-Za-z0-9._-]{8,64}");
    private static final Logger LOG = LoggerFactory.getLogger(ErrorContainmentFilter.class);

    @Override
    protected boolean shouldNotFilterAsyncDispatch() { return false; }

    @Override
    protected boolean shouldNotFilterErrorDispatch() { return false; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        Object existing = req.getAttribute(ATTRIBUTE);
        String inbound = req.getHeader(HEADER);
        String id = existing != null ? existing.toString() : inbound != null && ACCEPTABLE.matcher(inbound).matches() ? inbound : UUID.randomUUID().toString();
        req.setAttribute(ATTRIBUTE, id);
        res.setHeader(HEADER, id);
        MDC.put("correlationId", id);
        try {
            chain.doFilter(req, res);
        } catch (Throwable t) {
            if (t instanceof Error && !(t instanceof AssertionError)) throw (Error) t; // OOM and friends: not ours to mask
            Throwable root = t;
            while (root.getCause() != null && root.getCause() != root) root = root.getCause();
            LOG.error("unhandled exception correlationId={} type={} root={}", id, t.getClass().getName(), root.getClass().getName());
            Problems.write(res, 500, "internal-error", "Internal Server Error", "An unexpected error occurred. Quote the correlation id to support.", id);
        } finally {
            MDC.remove("correlationId");
        }
    }
}
