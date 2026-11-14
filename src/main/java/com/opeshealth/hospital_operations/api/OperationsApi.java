package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;

/** Shared gate: verified tenant context + per-tenant flag {@code api.hospital_operations} (default OFF => 404). */
abstract class OperationsApi {
    static final String FLAG = "api.hospital_operations";
    private final TenantFeatureFlags flags;

    OperationsApi(TenantFeatureFlags flags) { this.flags = flags; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new OperationsException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new OperationsException(Kind.INVALID, "Idempotency-Key header is required");
        return key;
    }

    static <E> E parse(String v, java.util.function.Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new OperationsException(Kind.INVALID, "invalid " + what); }
    }

    static java.time.Instant instant(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return java.time.OffsetDateTime.parse(v).toInstant(); } catch (java.time.format.DateTimeParseException e) { throw new OperationsException(Kind.INVALID, "invalid " + what + " (ISO-8601 with offset)"); }
    }
}
