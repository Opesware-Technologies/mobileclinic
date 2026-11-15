package com.opeshealth.patient_access.domain;

import java.time.Instant;

/**
 * Link between a portal account (the subject of a patient token) and a patient record (D421). The link is the ONLY authority by which a token with
 * role {@code patient} may read a patient's data. Revoked links stay as history.
 */
public record PortalLink(String id, String patientId, String accountId, Status status, String linkedBy, Instant linkedAt, String revokedBy, Instant revokedAt) {
    public enum Status { ACTIVE, REVOKED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public PortalLink {
        if (patientId == null || patientId.isBlank()) throw new IllegalArgumentException("patient is required");
        if (accountId == null || accountId.isBlank()) throw new IllegalArgumentException("account is required");
        if (status == null) status = Status.ACTIVE;
    }

    public boolean active() { return status == Status.ACTIVE; }
}
