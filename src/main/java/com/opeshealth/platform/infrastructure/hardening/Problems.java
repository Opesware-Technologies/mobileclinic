package com.opeshealth.platform.infrastructure.hardening;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Writes RFC 9457 problem+json bodies from FIXED strings only (nothing request- or exception-derived ever reaches the body). */
final class Problems {
    static final String BASE = "https://opeshealth.example/problems/";

    private Problems() {}

    static void write(HttpServletResponse res, int status, String slug, String title, String detail, String correlationId) throws IOException {
        if (res.isCommitted()) return;
        res.resetBuffer();
        res.setStatus(status);
        res.setContentType("application/problem+json");
        res.setCharacterEncoding("UTF-8");
        StringBuilder b = new StringBuilder(256);
        b.append("{\"type\":\"").append(BASE).append(slug).append("\",\"title\":\"").append(title).append("\",\"status\":").append(status)
                .append(",\"detail\":\"").append(detail).append('"');
        if (correlationId != null) b.append(",\"correlationId\":\"").append(correlationId).append('"');
        b.append('}');
        res.getOutputStream().write(b.toString().getBytes(StandardCharsets.UTF_8));
        res.flushBuffer();
    }
}
