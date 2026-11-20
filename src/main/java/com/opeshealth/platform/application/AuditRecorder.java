package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;

/**
 * Port through which domain modules write to the tenant audit trail (TypeScript {@code logActivity}) without depending on governance (D250). Implemented by
 * governance over its hash-chained {@code AuditTrail}; the entry joins the caller's transaction, so it commits or rolls back with the business change.
 *
 * <p>Rules for callers: {@code action} must be a TypeScript {@code AuditAction} written at the same business step the TypeScript audited (no invented events);
 * the actor always comes from the verified {@link TenantContext}; {@code details} must NOT contain patient-identifying data, clinical content or secrets: use
 * record ids, document numbers and amounts only (the TypeScript wrote names and diagnoses into details; that is intentionally not ported).
 */
public interface AuditRecorder {
    void record(TenantContext ctx, String facilityId, String action, String entityId, String details);

    /**
     * Structured, PHI-free context of an entry (hashed into the chain, hash version 2). {@code beforeJson}/{@code afterJson}: changed fields only as a JSON object
     * of ids and codes (no free text: string values must be short tokens); {@code purpose}: stated reason (required for BREAK_GLASS_ACCESS); device, app version
     * and client time as reported by the client. {@code refused}: the attempt was refused (entry status FAILURE).
     */
    record Structured(String beforeJson, String afterJson, String purpose, String deviceId, String appVersion, java.time.Instant clientTime, boolean refused) {
        public static Structured after(String afterJson) { return new Structured(null, afterJson, null, null, null, null, false); }
        public static Structured change(String beforeJson, String afterJson) { return new Structured(beforeJson, afterJson, null, null, null, null, false); }
        public Structured refusedAttempt() { return new Structured(beforeJson, afterJson, purpose, deviceId, appVersion, clientTime, true); }
    }

    /** As {@link #record(TenantContext, String, String, String, String)} with structured fields. Without a structured-capable trail it records the plain entry. */
    default void record(TenantContext ctx, String facilityId, String action, String entityId, String details, Structured structured) {
        record(ctx, facilityId, action, entityId, details);
    }

    /** For tests and tools that construct services without a Spring context; production beans are always wired with the governance recorder. */
    AuditRecorder NONE = new AuditRecorder() {
        @Override public void record(TenantContext ctx, String facilityId, String action, String entityId, String details) { }
        @Override public void record(TenantContext ctx, String facilityId, String action, String entityId, String details, Structured structured) { }
    };
}
