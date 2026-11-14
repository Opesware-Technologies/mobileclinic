package com.opeshealth.platform.application.identity;

/**
 * Authentication/authorisation failure of the identity bridge. {@link Kind} decides the HTTP status (401 or 403); {@link Reason}
 * is for logs and tests only and is never sent to the client (threat T11). The message never contains token content.
 */
public class IdentityException extends RuntimeException {
    public enum Kind { UNAUTHENTICATED, FORBIDDEN }

    public enum Reason {
        MALFORMED(Kind.UNAUTHENTICATED), ALGORITHM(Kind.UNAUTHENTICATED), HEADER(Kind.UNAUTHENTICATED), KEY(Kind.UNAUTHENTICATED),
        SIGNATURE(Kind.UNAUTHENTICATED), ISSUER(Kind.UNAUTHENTICATED), AUDIENCE(Kind.UNAUTHENTICATED), SUBJECT(Kind.UNAUTHENTICATED),
        EXPIRED(Kind.UNAUTHENTICATED), NOT_YET_VALID(Kind.UNAUTHENTICATED), LIFETIME(Kind.UNAUTHENTICATED),
        KEYS_UNAVAILABLE(Kind.UNAUTHENTICATED), STALE_MEMBERSHIP(Kind.UNAUTHENTICATED),
        NO_MEMBERSHIP(Kind.FORBIDDEN), USER_INACTIVE(Kind.FORBIDDEN), TENANT_BLOCKED(Kind.FORBIDDEN),
        TENANT_CLAIM_CONFLICT(Kind.FORBIDDEN), NO_TENANT_CLAIM(Kind.FORBIDDEN);

        private final Kind kind;

        Reason(Kind kind) { this.kind = kind; }

        public Kind kind() { return kind; }
    }

    private final Reason reason;

    public IdentityException(Reason reason) {
        super("identity bridge refused the request: " + reason.name());
        this.reason = reason;
    }

    public Reason reason() { return reason; }

    public Kind kind() { return reason.kind(); }
}
