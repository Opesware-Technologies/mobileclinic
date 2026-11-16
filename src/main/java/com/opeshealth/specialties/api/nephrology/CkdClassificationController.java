package com.opeshealth.specialties.api.nephrology;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.domain.nephrology.KdigoCkd;
import com.opeshealth.specialties.domain.nephrology.KdigoCkd.*;
import java.math.BigDecimal;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Module 29 CKD classification calculator (KDIGO 2012/2024). Stateless: nothing is stored. Flag api.nephrology (default OFF => 404), then role (403, placeholders admin|clinician), then
 * body (400). The result always says a clinician must review it; eGFR is supplied, never computed.
 */
@RestController
@RequestMapping("/api/v1/specialties/nephrology-scores")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CkdClassificationController {
    public static final String FLAG = "api.nephrology";
    public static final Set<String> ROLES = Set.of("admin", "clinician");

    /** Fields are loose (Object) so a wrong type is rejected AFTER the role check, never before. */
    public record CkdBody(Object egfr, Object acr, Object acrUnit, Object albuminuriaCategory) {}
    public record CkdView(String gfrCategory, String albuminuriaCategory, String riskLevel, String standard, String note) {}

    private final TenantFeatureFlags flags;

    public CkdClassificationController(TenantFeatureFlags flags) { this.flags = flags; }

    @PostMapping("/ckd-classification")
    public CkdView classify(@RequestBody(required = false) CkdBody in) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
        if (in == null || in.egfr() == null) throw new Failure(Kind.INVALID, "egfr (mL/min/1.73 m2) is required");
        BigDecimal egfr = num(in.egfr(), "egfr", 400);
        Alb alb = null;
        if (in.acr() != null && in.albuminuriaCategory() != null) throw new Failure(Kind.INVALID, "give acr or albuminuriaCategory, not both");
        try {
            if (in.acr() != null) {
                AcrUnit unit = in.acrUnit() == null ? AcrUnit.MG_PER_G : AcrUnit.valueOf(in.acrUnit().toString().toUpperCase(java.util.Locale.ROOT));
                alb = KdigoCkd.albuminuriaCategory(num(in.acr(), "acr", 1_000_000), unit);
            } else if (in.albuminuriaCategory() != null) {
                alb = Alb.valueOf(in.albuminuriaCategory().toString().toUpperCase(java.util.Locale.ROOT));
            }
            Result r = KdigoCkd.classify(egfr, alb);
            return new CkdView(r.gfr().label(), r.albuminuria() == null ? null : r.albuminuria().name(), r.risk() == null ? null : r.risk().db(), KdigoCkd.STANDARD,
                    "Classification of a supplied eGFR only. CKD requires an abnormality present for more than 3 months; clinician review required.");
        } catch (IllegalArgumentException e) {
            throw new Failure(Kind.INVALID, "invalid value: " + e.getMessage());
        }
    }

    private static BigDecimal num(Object v, String what, int max) {
        try {
            BigDecimal d = new BigDecimal(v.toString());
            if (d.signum() < 0 || d.compareTo(BigDecimal.valueOf(max)) > 0) throw new Failure(Kind.INVALID, what + " out of range");
            return d;
        } catch (NumberFormatException e) {
            throw new Failure(Kind.INVALID, what + " must be a number");
        }
    }
}
