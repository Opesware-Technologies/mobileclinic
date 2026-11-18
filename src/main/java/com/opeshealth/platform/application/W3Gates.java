package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.W3Gate;
import com.opeshealth.platform.domain.TenantContext;

/** Port every W3 record control consults in the SERVICE layer. Default OFF: a missing row, a missing wiring or a missing tenant is OFF. */
public interface W3Gates {
    boolean isOn(TenantContext ctx, W3Gate gate);

    /** @throws W3FeatureNotEnabledException when the gate is OFF */
    default void require(TenantContext ctx, W3Gate gate) {
        if (!isOn(ctx, gate)) throw new W3FeatureNotEnabledException(gate);
    }

    /** Everything OFF: the value services start with until a real implementation is wired. */
    W3Gates ALL_OFF = (ctx, gate) -> false;
}
