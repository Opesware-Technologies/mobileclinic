package com.opeshealth.workforce.domain;

import java.time.Instant;
import java.time.LocalDate;

/** Staff licence and credential register (blueprint module 70, BUILDING, D1390). No licence types or validity periods are built in. */
public final class Credentials {
    private Credentials() {}

    public enum Status {
        ACTIVE("active"), SUSPENDED("suspended"), REVOKED("revoked");
        private final String db;
        Status(String db) { this.db = db; }
        public String db() { return db; }
        public static Status fromDb(String v) {
            for (Status s : values()) if (s.db.equals(v)) return s;
            throw new IllegalArgumentException("unknown credential status");
        }
        /** active <-> suspended; anything non-revoked -> revoked; revoked is terminal. */
        public boolean canMoveTo(Status next) { return this != REVOKED && this != next; }
    }

    public static class CredentialValidationException extends RuntimeException {
        public CredentialValidationException(String m) { super(m); }
    }

    public record Credential(String id, String facilityId, String staffId, String kind, String number, String issuer, LocalDate issuedOn, LocalDate expiresOn, Status status, String note,
                             String createdBy, Instant createdAt, Instant updatedAt, long version) {
        public Credential {
            req(staffId, "staffId"); req(kind, "kind"); req(number, "number"); req(issuer, "issuer");
            if (issuedOn == null) throw new CredentialValidationException("issuedOn is required");
            if (expiresOn != null && expiresOn.isBefore(issuedOn)) throw new CredentialValidationException("expiresOn cannot be before issuedOn");
            if (note != null && note.length() > 500) throw new CredentialValidationException("note is too long");
        }
        private static void req(String v, String n) { if (v == null || v.isBlank()) throw new CredentialValidationException(n + " is required"); }

        public Credential moveTo(Status next, Instant now) {
            if (!status.canMoveTo(next)) throw new CredentialValidationException("cannot move a " + status.db() + " credential to " + next.db());
            return new Credential(id, facilityId, staffId, kind, number, issuer, issuedOn, expiresOn, next, note, createdBy, createdAt, now, version);
        }

        /** Renewal: only the expiry date changes (and must not precede the issue date); revoked credentials cannot be renewed. */
        public Credential renew(LocalDate newExpiry, Instant now) {
            if (status == Status.REVOKED) throw new CredentialValidationException("a revoked credential cannot be renewed");
            if (newExpiry == null) throw new CredentialValidationException("expiresOn is required");
            return new Credential(id, facilityId, staffId, kind, number, issuer, issuedOn, newExpiry, status, note, createdBy, createdAt, now, version);
        }
    }
}
