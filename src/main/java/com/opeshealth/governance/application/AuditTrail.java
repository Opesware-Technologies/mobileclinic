package com.opeshealth.governance.application;

import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.platform.domain.TenantContext;

/**
 * Reusable application-level audit port (TypeScript {@code logActivity} / {@code recordGlobalAuditLog}). Other modules call this from their services; it joins the
 * caller's tenant-scoped transaction when there is one (so the audit row commits or rolls back together with the business change) and opens its own otherwise.
 * The actor is ALWAYS taken from the verified {@link TenantContext}; there is no parameter to supply or override it. Callers must not pass secrets or patient
 * identifying data in {@code details}: identify records by id only.
 */
public interface AuditTrail {
    /** Tenant chain. {@code action} must be a TypeScript {@code AuditAction}. */
    Entry record(TenantContext ctx, String facilityId, String action, String entityId, String details, Status status);

    /**
     * Tenant chain with structured, hashed context (hash version 2): changed fields before/after (ids and codes only), stated purpose, device, app version,
     * client time. Implementations validate the JSON (objects of short token values, no free text).
     */
    default Entry record(TenantContext ctx, String facilityId, String action, String entityId, String details, Status status, com.opeshealth.governance.domain.AuditEntries.Extra extra) {
        throw new UnsupportedOperationException("this audit trail cannot record structured fields");
    }

    /** Platform chain (SaaS administration, TypeScript {@code PlatformGlobalAuditEntry}); the actor must hold {@code saas_admin}. */
    Entry recordPlatform(TenantContext ctx, String action, String facilityId, String facilityName, String details);

    /** Platform chain, status FAILURE: a refused attempt (e.g. 403). Implementations that cannot record it must fail, never drop it silently. */
    default Entry recordPlatformRefused(TenantContext ctx, String action, String facilityId, String facilityName, String details) {
        throw new UnsupportedOperationException("this audit trail cannot record a refused platform attempt");
    }
}
