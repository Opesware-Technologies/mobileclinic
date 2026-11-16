package com.opeshealth.outpatient_clinical.api.flow;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.function.Function;

/** Shared gate: per-tenant flag api.outpatient_clinical (default OFF => 404, D1300). */
final class FlowGate {
    static final String FLAG = "api.outpatient_clinical";
    private FlowGate() {}

    static TenantContext gate(TenantFeatureFlags flags) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static <E> E parse(String v, Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }

    static java.time.Instant instant(String v, String what) {
        if (v == null) return null;
        try { return java.time.Instant.parse(v); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }
}
