package com.opeshealth.platform.infrastructure.hardening;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bounds the request body. A declared Content-Length above the limit is answered 413 before any byte is read; a chunked or lying body is cut off by a
 * counting stream as soon as it passes the limit (the framework reports that read failure as 400, or 413 if it surfaces here).
 */
public class RequestSizeLimitFilter extends OncePerRequestFilter {
    private final long max;

    public RequestSizeLimitFilter(long maxBytes) {
        if (maxBytes < 1) throw new IllegalArgumentException("max body bytes must be positive");
        this.max = maxBytes;
    }

    static final class TooLarge extends IOException {
        TooLarge() { super("request body too large"); }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        if (req.getContentLengthLong() > max) {
            tooLarge(req, res);
            return;
        }
        try {
            chain.doFilter(new Limited(req, max), res);
        } catch (ServletException | IOException e) {
            if (!res.isCommitted() && causedByTooLarge(e)) { tooLarge(req, res); return; }
            throw e;
        }
    }

    private static boolean causedByTooLarge(Throwable t) {
        for (int i = 0; t != null && i < 10; i++, t = t.getCause()) if (t instanceof TooLarge) return true;
        return false;
    }

    private void tooLarge(HttpServletRequest req, HttpServletResponse res) throws IOException {
        Object id = req.getAttribute(ErrorContainmentFilter.ATTRIBUTE);
        Problems.write(res, 413, "payload-too-large", "Payload Too Large", "The request body exceeds the allowed size.", id == null ? null : id.toString());
    }

    private static final class Limited extends HttpServletRequestWrapper {
        private final long max;
        private ServletInputStream stream;

        Limited(HttpServletRequest r, long max) { super(r); this.max = max; }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (stream == null) stream = new Counting(super.getInputStream(), max);
            return stream;
        }

        @Override
        public BufferedReader getReader() throws IOException {
            String enc = getCharacterEncoding();
            return new BufferedReader(new InputStreamReader(getInputStream(), enc == null ? "UTF-8" : enc));
        }
    }

    private static final class Counting extends ServletInputStream {
        private final ServletInputStream in;
        private final long max;
        private long seen;

        Counting(ServletInputStream in, long max) { this.in = in; this.max = max; }

        private void add(long n) throws IOException {
            if (n > 0 && (seen += n) > max) throw new TooLarge();
        }

        @Override public int read() throws IOException { int b = in.read(); if (b >= 0) add(1); return b; }
        @Override public int read(byte[] b, int off, int len) throws IOException { int n = in.read(b, off, len); add(n); return n; }
        @Override public boolean isFinished() { return in.isFinished(); }
        @Override public boolean isReady() { return in.isReady(); }
        @Override public void setReadListener(ReadListener l) { in.setReadListener(l); }
    }
}
