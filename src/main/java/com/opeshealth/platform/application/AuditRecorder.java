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

    /** For tests and tools that construct services without a Spring context; production beans are always wired with the governance recorder. */
    AuditRecorder NONE = (ctx, facilityId, action, entityId, details) -> { };
}
