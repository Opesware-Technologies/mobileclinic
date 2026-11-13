package com.opeshealth.patient_access.domain;

import java.time.Instant;

/** Append-only verification log entry (TypeScript {@code InsuranceVerificationLog}). */
public record InsuranceVerification(String id, String policyId, Instant verifiedAt, Result status, String message, String verifiedBy,
                                    boolean offlineOverride) {
    public enum Result { VERIFIED, DENIED, ERROR;
        public String db() { return name().toLowerCase(); }
        public static Result fromDb(String s) { return valueOf(s.toUpperCase()); }
    }
}
