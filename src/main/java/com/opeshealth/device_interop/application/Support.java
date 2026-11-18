package com.opeshealth.device_interop.application;

import com.opeshealth.device_interop.application.DeviceInteropException.Kind;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/** Shared helpers of the three services: role check first, idempotency replay, clock. */
final class Support {
    private Support() {}

    static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new DeviceInteropException(Kind.FORBIDDEN, "role not permitted");
    }

    static Instant now(Clock c) { return Instant.now(c).truncatedTo(ChronoUnit.MICROS); }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    /** Returns the prior result id when the key was already used with the SAME request; throws when reused with a different one. */
    static String replay(IdempotencyKeys idem, TenantContext ctx, String key, String hash) {
        if (key == null || idem == null) return null;
        var prior = idem.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(hash)) throw new DeviceInteropException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }
}
