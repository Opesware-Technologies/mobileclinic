package com.opeshealth.care_plans.application;

import com.opeshealth.care_plans.application.CarePlanException.Kind;
import com.opeshealth.care_plans.application.CarePlanModels.Enrolment;
import com.opeshealth.care_plans.domain.CarePlans;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.function.Supplier;

/** Shared helpers of the care_plans services (validation, role and facility checks, JSON payloads for the outbox). */
final class CarePlanSupport {
    private CarePlanSupport() {}

    static final String FLAG = "api.care_plans";

    static void role(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new CarePlanException(Kind.FORBIDDEN, "role not permitted");
    }

    static void facility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new CarePlanException(Kind.FACILITY_FORBIDDEN, "facility not permitted");
    }

    static String key(String k) {
        if (k == null || k.isBlank()) throw new CarePlanException(Kind.INVALID, "Idempotency-Key header is required");
        if (k.length() > 120) throw new CarePlanException(Kind.INVALID, "Idempotency-Key is too long");
        return k;
    }

    static long version(Long v) {
        if (v == null) throw new CarePlanException(Kind.INVALID, "If-Match header (version) is required");
        if (v < 0) throw new CarePlanException(Kind.INVALID, "invalid If-Match");
        return v;
    }

    static void sameVersion(long current, long expected) {
        if (current != expected) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
    }

    static String need(String s, String name, int max) {
        String v = opt(s, name, max);
        if (v == null) throw new CarePlanException(Kind.INVALID, name + " is required");
        return v;
    }

    static String opt(String s, String name, int max) {
        if (s == null || s.isBlank()) return null;
        String v = s.trim();
        if (v.length() > max) throw new CarePlanException(Kind.INVALID, name + " is too long (max " + max + ")");
        return v;
    }

    /** Domain validation errors become 400; domain state errors become 409. */
    static <T> T valid(Supplier<T> s) {
        try {
            return s.get();
        } catch (CarePlans.Invalid e) {
            throw new CarePlanException(Kind.INVALID, e.getMessage());
        } catch (IllegalStateException e) {
            throw new CarePlanException(Kind.STATE_CONFLICT, e.getMessage());
        }
    }

    static Instant now() { return Instant.now().truncatedTo(ChronoUnit.MICROS); }

    static int bound(int limit) { return Math.max(1, Math.min(limit, 200)); }

    static String json(Object... kv) {
        StringBuilder b = new StringBuilder("{");
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (i > 0) b.append(',');
            b.append('"').append(kv[i]).append("\":");
            Object v = kv[i + 1];
            if (v == null) b.append("null");
            else if (v instanceof Number || v instanceof Boolean) b.append(v);
            else b.append('"').append(v.toString().replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        }
        return b.append('}').toString();
    }

    /** Care-team rule: admin of the facility, or a member of the enrolment's care team (primary clinician or team). */
    static void teamAccess(TenantContext ctx, Enrolment e) {
        facility(ctx, e.facilityId());
        if (ctx.roles().contains("admin")) return;
        if (!e.onTeam(ctx.actorId())) throw new CarePlanException(Kind.FORBIDDEN, "not on this patient's care team");
    }
}
