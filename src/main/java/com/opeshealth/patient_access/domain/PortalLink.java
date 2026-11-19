package com.opeshealth.patient_access.domain;

import java.time.Instant;
import java.util.Set;

/**
 * Link between a portal account (the subject of a patient token) and a patient record (D421). The link is the ONLY authority by which a token with
 * role {@code patient} may read a patient's data. Revoked links stay as history.
 *
 * <p>S-11: {@code relationship} (self | guardian | caregiver), {@code scopes} (null = every portal area) and {@code validUntil} (null = no end).
 */
public record PortalLink(String id, String patientId, String accountId, Status status, String linkedBy, Instant linkedAt, String revokedBy, Instant revokedAt,
                         Relationship relationship, Set<String> scopes, Instant validUntil) {
    public enum Status { ACTIVE, REVOKED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Relationship { SELF, GUARDIAN, CAREGIVER;
        public String db() { return name().toLowerCase(); }
        public static Relationship fromDb(String s) { return s == null ? SELF : valueOf(s.toUpperCase()); }
    }

    /** Portal areas a link can be scoped to; each portal endpoint belongs to exactly one. */
    public static final Set<String> SCOPES = Set.of("demographics", "contact", "appointments", "results", "documents", "medications", "billing", "messages");

    public PortalLink {
        if (patientId == null || patientId.isBlank()) throw new IllegalArgumentException("patient is required");
        if (accountId == null || accountId.isBlank()) throw new IllegalArgumentException("account is required");
        if (status == null) status = Status.ACTIVE;
        if (relationship == null) relationship = Relationship.SELF;
        if (scopes != null) {
            if (!SCOPES.containsAll(scopes)) throw new IllegalArgumentException("unknown scope");
            scopes = Set.copyOf(scopes);
        }
    }

    public PortalLink(String id, String patientId, String accountId, Status status, String linkedBy, Instant linkedAt, String revokedBy, Instant revokedAt) {
        this(id, patientId, accountId, status, linkedBy, linkedAt, revokedBy, revokedAt, Relationship.SELF, null, null);
    }

    public boolean active() { return status == Status.ACTIVE; }

    /** Active and not past {@code validUntil}. */
    public boolean usable(Instant now) { return active() && (validUntil == null || now.isBefore(validUntil)); }

    /** {@code scope} null = no specific area (a non-HTTP caller): any usable link. An unknown area needs an unscoped link. */
    public boolean allows(String scope) { return scope == null || scopes == null || scopes.contains(scope); }
}
