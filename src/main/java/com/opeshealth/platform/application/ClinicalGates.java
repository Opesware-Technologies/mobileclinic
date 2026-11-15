package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;

/** Port every clinical rule consults in the SERVICE layer. Default OFF: a missing row, a missing wiring or a missing tenant is OFF. */
public interface ClinicalGates {
    boolean isOn(TenantContext ctx, ClinicalGate gate);

    /** @throws FeatureNotEnabledException when the gate is OFF */
    default void require(TenantContext ctx, ClinicalGate gate) {
        if (!isOn(ctx, gate)) throw new FeatureNotEnabledException(gate);
    }

    /** Everything OFF: the value services start with until a real implementation is wired. */
    ClinicalGates ALL_OFF = (ctx, gate) -> false;
}
