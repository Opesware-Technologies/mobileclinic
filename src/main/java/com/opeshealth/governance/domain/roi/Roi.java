package com.opeshealth.governance.domain.roi;

import java.time.Instant;
import java.util.Locale;

/**
 * Module 78 release of information (verification required, from memory: HIPAA Privacy Rule 45 CFR 164.528, 164.514(h), 164.508, 164.502(b)).
 * requested -> authority_checked -> approved -> released, or denied (with a reason) before release. No turnaround time or retention period is built in.
 */
public final class Roi {
    private Roi() {}

    public enum RequesterKind { PATIENT, REPRESENTATIVE, INSURER, COURT, AUTHORITY, OTHER;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static RequesterKind fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public enum Status { REQUESTED, AUTHORITY_CHECKED, APPROVED, RELEASED, DENIED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public record Request(String id, String facilityId, String patientId, String requesterName, RequesterKind requesterKind, String purpose, Status status, String authorityBasis, String authorityCheckedBy,
                          Instant authorityCheckedAt, String decidedBy, Instant decidedAt, String denialReason, String releasedBy, Instant releasedAt, String createdBy, Instant createdAt, Instant updatedAt, long version) {}

    public record Redaction(String id, String requestId, String itemRef, String reason, String createdBy, Instant createdAt) {}

    public record Disclosure(String id, String facilityId, String patientId, String requestId, Instant disclosedAt, String recipientName, String recipientAddress, String description, String purpose, String disclosedBy) {}
}
