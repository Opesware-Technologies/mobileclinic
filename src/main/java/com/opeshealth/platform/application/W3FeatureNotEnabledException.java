package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.W3Gate;

/** A W3 record gate is OFF for the tenant. Mapped to an RFC 9457 problem with code FEATURE_NOT_ENABLED; never replaced by a silent default value. */
public class W3FeatureNotEnabledException extends RuntimeException {
    private final W3Gate gate;

    public W3FeatureNotEnabledException(W3Gate gate) {
        super("the record control '" + gate.key() + "' is not enabled for this organisation (sign-off pending)");
        this.gate = gate;
    }

    public W3Gate gate() { return gate; }
}
