package com.opeshealth.diagnostics.application.bloodbank;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.domain.BloodCompatibility;
import com.opeshealth.diagnostics.domain.BloodCompatibility.*;
import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Objects;
import java.util.Set;

/** Role, then the per-tenant gate {@code blood_compatibility} (default OFF), then the pure AABB table lookup. */
public class BloodCompatibilityService {
    public static final Set<String> ROLES = Set.of("admin", "clinician");
    private final ClinicalGates gates;

    public BloodCompatibilityService(ClinicalGates gates) { this.gates = Objects.requireNonNull(gates, "gates"); }

    public Evaluation evaluate(TenantContext ctx, String component, String recAbo, String recRh, String unitAbo, String unitRh, String screen, boolean confirmedTwice) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new DiagnosticsException(Kind.FORBIDDEN, "role not permitted");
        gates.require(ctx, ClinicalGate.BLOOD_COMPATIBILITY);
        return BloodCompatibility.evaluate(Component.valueOf(up(component)), Abo.valueOf(up(recAbo)), Rh.valueOf(up(recRh)), Abo.valueOf(up(unitAbo)), Rh.valueOf(up(unitRh)),
                AntibodyScreen.valueOf(up(screen)), confirmedTwice);
    }

    private static String up(String s) { if (s == null) throw new IllegalArgumentException("missing"); return s.trim().toUpperCase(); }
}
