package com.opeshealth.platform.application;

/**
 * Shared-kernel port for operational metrics (D270). The application layer reports bounded, low-cardinality facts only: enum outcomes, entity
 * types, job names and counts. NEVER pass PHI or a tenant/facility/patient/actor identifier as a dimension; the adapter turns these calls into
 * Micrometer meters without any such tag (D271). {@link #NOOP} is the default for hand-built services and tests.
 */
public interface OpesMetrics {
    /** Sync request kinds. */
    enum SyncRequest { PUSH, PULL }

    /** Why an API-key request was refused. */
    enum ApiKeyFailure { UNAUTHENTICATED, FORBIDDEN, RATE_LIMITED }

    /** Outcome of one webhook delivery attempt. */
    enum WebhookOutcome { SUCCESS, FAILURE, RETRY }

    default void syncRequest(SyncRequest kind) {}

    /** One pushed record's outcome; {@code entity} is a sync entity type (a fixed catalogue), {@code status} a SyncService.Status name. */
    default void syncRecord(String entity, String status) {}

    /** One job execution for one tenant; {@code job} is the TenantJob's stable name. */
    default void jobRun(String job, long durationNanos, boolean failed) {}

    /** An idempotency-key lookup found a prior result (an offline/client retry). */
    default void idempotencyReplay() {}

    default void apiKeyFailure(ApiKeyFailure reason) {}

    default void webhookDelivery(WebhookOutcome outcome) {}

    /** Outcome of one scheduled audit-chain verification (D352). */
    enum AuditVerification { INTACT, BROKEN, ERROR }

    /** One audit-chain verification by the scheduled job (D352); outcome only, never a tenant tag. */
    default void auditVerification(AuditVerification outcome) {}

    /**
     * Outbox backlog observed for one tenant. {@code scopeKey} is used ONLY as an in-memory aggregation key (so the gauges can sum/max across
     * tenants); it is never exported as a tag.
     */
    default void outboxBacklog(String scopeKey, long unpublished, long oldestAgeSeconds) {}

    OpesMetrics NOOP = new OpesMetrics() {};
}
