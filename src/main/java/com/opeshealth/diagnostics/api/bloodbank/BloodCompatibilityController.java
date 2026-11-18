package com.opeshealth.diagnostics.api.bloodbank;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.application.bloodbank.BloodCompatibilityService;
import com.opeshealth.diagnostics.domain.BloodCompatibility.Evaluation;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Stateless ABO/Rh compatibility evaluation for red cells and plasma (AABB tables). Order: flag {@code api.blood_bank} (404 when off), role (admin, clinician), gate
 * {@code blood_compatibility} (403 FEATURE_NOT_ENABLED, default OFF), then the body. Nothing is stored; the decision record is a {@code crossmatch_decision} form record.
 */
@RestController
@RequestMapping("/api/v1/diagnostics/blood-bank/compatibility-evaluations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BloodCompatibilityController {
    public record EvaluationRequest(String component, String recipientAbo, String recipientRh, String unitAbo, String unitRh, String antibodyScreen, Boolean recipientGroupConfirmedTwice) {}

    private final BloodCompatibilityService service;
    private final TenantFeatureFlags flags;

    public BloodCompatibilityController(BloodCompatibilityService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    @PostMapping
    public Evaluation evaluate(@RequestBody EvaluationRequest in) {
        var ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, "api.blood_bank")) throw new DiagnosticsException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        try {
            return service.evaluate(ctx, in.component(), in.recipientAbo(), in.recipientRh(), in.unitAbo(), in.unitRh(), in.antibodyScreen(), Boolean.TRUE.equals(in.recipientGroupConfirmedTwice()));
        } catch (IllegalArgumentException e) {
            throw new DiagnosticsException(Kind.INVALID, "invalid request value");
        }
    }
}
