package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.domain.ControlPlane.Metrics;
import com.opeshealth.control_plane.domain.ControlPlane.Session;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Port over the platform-owned control-plane store (SECURITY DEFINER functions, V1070). Every method must run in a transaction that
 * {@link #bindActor} has marked with the verified platform actor, otherwise the database refuses it.
 */
public interface ControlPlaneRepository {
    record Plan(String planId, String displayName, Long monthlyFeeXaf) {}

    record TenantRow(String tenantId, String displayName, boolean demo, Instant createdAt, String planId, String status, Long monthlyFeeXaf, String billingCycle,
                     String legalEntity, String minsanteCode, String category, String region, String district, String address, Integer bedCapacity,
                     List<String> activeModules, List<String> facilityIds) {}

    record Provision(String tenantId, String displayName, boolean demo, String facilityId, String facilityName, String facilityLevel, String legalEntity, String minsanteCode,
                     String category, String region, String district, String address, String directorName, String directorEmail, String directorPhone, String adminEmail,
                     String adminName, int bedCapacity, List<String> activeModules, String planId, String status, long monthlyFeeXaf, String billingCycle, Instant now) {}

    void bindActor(String actorId);

    List<Plan> plans();

    boolean setPlanFee(String planId, long fee);

    List<TenantRow> tenants(String tenantId, String after, int limit);

    /** @throws DuplicateException tenant id, facility or MINSANTE code already exists */
    void provision(Provision p);

    /** Returns the previous status, or empty when the tenant has no subscription. @throws DeprovisionedException when the tenant is deprovisioned. */
    Optional<String> updateSubscription(String tenantId, String planId, String status, Long fee, String cycle, Instant now);

    Metrics metrics();

    boolean startImpersonation(String sessionId, String tenantId, String reason, Instant started, Instant expires);

    Optional<Session> session(String sessionId);

    boolean endImpersonation(String sessionId, Instant at);

    /** One usage count (D350): month 'YYYY-MM' (UTC), source 'api_calls' | 'domain_events', module (API product or event module prefix). */
    record UsageRow(String month, String source, String module, long count) {}

    /** Last verification of one audit chain (D351/D352); all fields but chain are null when the chain was never verified. */
    record ChainCheckRow(String chain, String outcome, Boolean intact, Long entriesChecked, Long firstBrokenSeq, Instant verifiedAt) {}

    record HealthRow(Instant lastSyncPushAt, long outboxUnpublished, Instant outboxOldestUnpublishedAt, List<ChainCheckRow> chains) {}

    /** Counts per month/source/module in [fromInclusive, toExclusive) from existing metering (api_usage_events, outbox_events). */
    List<UsageRow> usage(String tenantId, Instant fromInclusive, Instant toExclusive);

    HealthRow health(String tenantId);

    class DuplicateException extends RuntimeException { public DuplicateException(String m) { super(m); } }

    class DeprovisionedException extends RuntimeException { public DeprovisionedException(String m) { super(m); } }

    class UnknownReferenceException extends RuntimeException { public UnknownReferenceException(String m) { super(m); } }
}
