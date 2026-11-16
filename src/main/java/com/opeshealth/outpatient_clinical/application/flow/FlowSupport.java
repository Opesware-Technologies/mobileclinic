package com.opeshealth.outpatient_clinical.application.flow;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.Set;
import java.util.function.Function;

/** Shared guards for the G1 flow services: role check before the body, validation, idempotent replay. */
final class FlowSupport {
    private FlowSupport() {}

    static final Set<String> READ_ROLES = Set.of("admin", "clinician", "triage_nurse");
    static final Set<String> OPERATE_ROLES = Set.of("admin", "clinician", "triage_nurse");
    static final Set<String> CONFIG_ROLES = Set.of("admin");
    static final Set<String> CLINICAL_ROLES = Set.of("admin", "clinician");

    static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    static Failure invalid(String m) { return new Failure(Kind.INVALID, m); }
    static Failure conflict(String m) { return new Failure(Kind.STATE_CONFLICT, m); }

    static String required(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.trim().length() > max) throw invalid(what + " too long (max " + max + ")");
        return v.trim();
    }

    static String optional(String v, int max, String what) {
        if (v == null || v.isBlank()) return null;
        if (v.trim().length() > max) throw invalid(what + " too long (max " + max + ")");
        return v.trim();
    }

    static void facility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    static void checkVersion(long current, long ifMatch) {
        if (current != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + current);
    }

    /** Looks up a prior result for the key: empty = first use; a different request under the same key is a conflict (409). */
    static <T> java.util.Optional<T> replay(IdempotencyKeys idem, TenantContext ctx, String key, String hash, Function<String, T> loader) {
        if (idem == null) return java.util.Optional.empty();
        var prior = idem.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return java.util.Optional.empty();
        if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return java.util.Optional.of(loader.apply(prior.get().resultId()));
    }

    static void requireKey(String key) { if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required"); }

    static Instant micros(Instant i) { return i.truncatedTo(java.time.temporal.ChronoUnit.MICROS); }

}
