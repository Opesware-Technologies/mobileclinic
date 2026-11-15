package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.ClinicalGate;

/** A clinical gate is OFF for the tenant. Mapped to an RFC 9457 problem with code FEATURE_NOT_ENABLED; never replaced by a silent default value. */
public class FeatureNotEnabledException extends RuntimeException {
    private final ClinicalGate gate;

    public FeatureNotEnabledException(ClinicalGate gate) {
        super("the clinical rule '" + gate.key() + "' is not enabled for this organisation (clinical sign-off pending)");
        this.gate = gate;
    }

    public ClinicalGate gate() { return gate; }
}
