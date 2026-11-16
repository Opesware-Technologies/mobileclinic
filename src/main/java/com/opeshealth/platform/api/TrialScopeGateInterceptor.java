package com.opeshealth.platform.api;

import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TrialScopeRoutes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * W4 (D1101): server-side trial-scope gates. Runs before the controller reads the body. A request of a tenant whose gate is OFF (the default, also when no row
 * or no wiring exists) fails with FEATURE_NOT_ENABLED. A request with no verified tenant context is left to the controller, which fails closed on its own.
 */
public class TrialScopeGateInterceptor implements HandlerInterceptor {
    private final ClinicalGates gates;

    public TrialScopeGateInterceptor(ClinicalGates gates) { this.gates = gates; }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        var ctx = TenantContextHolder.get().orElse(null);
        if (ctx == null) return true;
        String path = req.getRequestURI().substring(req.getContextPath().length());
        TrialScopeRoutes.gateFor(path).ifPresent(g -> gates.require(ctx, g));
        if (TrialScopeRoutes.isPartnerApiRequest(req.getHeader("Authorization"))) gates.require(ctx, ClinicalGate.PARTNER_API_ACCESS);
        if (ctx.roles().stream().anyMatch(TrialScopeRoutes::isPatientPortalRole)) gates.require(ctx, ClinicalGate.PATIENT_PORTAL_REAL_DATA);
        return true;
    }
}
