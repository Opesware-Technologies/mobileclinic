package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.domain.ControlPlane.Metrics;
import com.opeshealth.control_plane.domain.ControlPlane.Session;
import com.opeshealth.control_plane.domain.Pricing;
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
                     List<String> activeModules, List<String> facilityIds, List<String> facilityPublicCodes) {}

    record Provision(String tenantId, String displayName, boolean demo, String facilityId, String facilityName, String facilityLevel, String legalEntity, String minsanteCode,
                     String category, String region, String district, String address, String directorName, String directorEmail, String directorPhone, String adminEmail,
                     String adminName, int bedCapacity, List<String> activeModules, String planId, String status, long monthlyFeeXaf, String billingCycle, Instant now) {}

    /** Sets the provisioned facility's workspace type and services (null = the type's defaults); returns the services stored. */
    List<String> setFacilityProfile(String tenantId, String facilityId, String facilityType, List<String> services, Instant now);

    /** Plan with its configurable entitlements (D360-D369); null limit = unlimited. */
    record PlanDetail(String planId, String displayName, Long monthlyFeeXaf, Integer maxBeds, Integer maxActiveStaffUsers, Integer maxFacilities, List<String> apiModules) {}

    record PricingRow(Pricing.Settings settings, Instant updatedAt, String updatedBy) {}

    record TrialRow(String status, Instant startedAt, Instant endsAt) {}

    /** A versioned statutory parameter set (D800), e.g. code cm_payroll; {@code params} is the JSON document. */
    record StatutorySet(long id, String code, String effectiveFrom, String status, String params, String sourceNote, Instant createdAt, String createdBy) {}

    List<StatutorySet> statutorySets(String code);

    /** Inserts a new set; @throws DuplicateException when the code already has a set with this effective date. */
    long addStatutorySet(String code, java.time.LocalDate effectiveFrom, String paramsJson, String status, String sourceNote);

    /** Per-contract platform billing terms (V36830); null grace or action = UNCONFIGURED. */
    record BillingTerms(String tenantId, String contractReference, Integer graceDays, String afterGraceAction, Instant overdueSince, long version, Instant updatedAt, String updatedBy) {}

    Optional<BillingTerms> billingTerms(String tenantId);

    /** New version; -1 = no such tenant, -2 = version conflict (expectedVersion 0 = never set). */
    long setBillingTerms(String tenantId, String contractReference, Integer graceDays, String afterGraceAction, long expectedVersion, String reason, Instant now);

    /** Marks or clears (null) the overdue date; new version, -1 = no such tenant. */
    long setBillingOverdue(String tenantId, Instant overdueSince, String reason, Instant now);

    void bindActor(String actorId);

    PricingRow pricing();

    void setPricing(Pricing.Settings s);

    List<PlanDetail> planDetails();

    /** @return false when the plan does not exist. */
    boolean setEntitlements(String planId, Pricing.Entitlements e);

    /** Sets trial dates once (never reset); false when already set or no subscription. */
    boolean setTrial(String tenantId, Instant start, Instant end);

    Optional<TrialRow> trial(String tenantId);

    /** Switches api.&lt;module&gt; ON for the tenant (never switches anything off). */
    void enableFlags(String tenantId, List<String> modules);

    List<Plan> plans();

    /** Applies an APPROVED plan fee (D1100): the database requires a draft proposal by a different person for exactly this change. */
    boolean applyPlanFee(long changeId, String planId, long fee);

    // ---- maker-checker (D1100)
    /** A proposed commercial change; {@code payload} holds the proposed values. */
    record ChangeRow(long id, String kind, String subjectKey, java.util.Map<String, Object> payload, String status, String maker, Instant madeAt, String checker, Instant decidedAt, String decisionNote, String appliedRef) {}
    record TrialCampaignRow(long id, String code, String tenantId, java.time.LocalDate effectiveFrom, boolean active, String label, java.time.LocalDate startsOn, java.time.LocalDate endsOn, Integer durationDays, Long creditXaf,
                            String eligibility, String conversionTerms, String note, long approvalId, Instant createdAt, String createdBy) {}
    record ContractTermsRow(long id, String tenantId, java.time.LocalDate effectiveFrom, boolean active, String billingCycle, Integer gracePeriodDays, String postGraceAction, String note, long approvalId, Instant createdAt, String createdBy) {}
    long proposeChange(String kind, String subjectKey, java.util.Map<String, Object> payload);
    /** One change (or the newest ones, optionally by status); {@code lock} takes the row lock for the rest of the transaction. */
    List<ChangeRow> changes(Long id, String status, int limit, boolean lock);
    boolean decideChange(long id, String status, String note, String appliedRef);
    long applyTrialCampaign(long changeId, TrialCampaignRow t);
    long applyContractTerms(long changeId, ContractTermsRow c);
    List<TrialCampaignRow> trialCampaigns();
    List<ContractTermsRow> contractTerms(String tenantId);

    // ---- subscription payment records (D1450)
    record SubscriptionPaymentRow(long id, String tenantId, String hospitalName, String planName, long amount, String currency, String provider, String idempotencyKey, Instant recordedAt, String recordedBy) {}
    /** Insert-only; a retry with the same (tenant, key) returns the original id. @throws UnknownReferenceException unknown tenant */
    record Recorded(long id, boolean created) {}
    Recorded recordSubscriptionPayment(String tenantId, String hospitalName, String planName, long amount, String currency, String provider, String idempotencyKey);
    /** Newest first; tenant null = all. */
    List<SubscriptionPaymentRow> subscriptionPayments(String tenantId, Long id, int limit);

    List<TenantRow> tenants(String tenantId, String after, int limit);

    /** @throws DuplicateException tenant id, facility or MINSANTE code already exists */
    void provision(Provision p);

    /** Returns the previous status, or empty when the tenant has no subscription. @throws DeprovisionedException when the tenant is deprovisioned. */
    Optional<String> updateSubscription(String tenantId, String planId, String status, Long fee, String cycle, Instant now);

    /** D330: one active 'admin' membership for a tenant that has none. Returns created | tenant_not_found | has_admin | subject_taken | unknown_facility. */
    String createFirstAdmin(String tenantId, String subjectId, String displayName, List<String> facilityIds, String reason, Instant now);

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

    /** Aggregate counts only (V57000, SECURITY DEFINER, fail closed without the platform actor); tenant null = all tenants, facility only with a tenant. */
    List<com.opeshealth.control_plane.domain.ControlPlane.MasterRecordCount> masterRecordCounts(String tenantId, String facilityId);

    class DuplicateException extends RuntimeException { public DuplicateException(String m) { super(m); } }

    class DeprovisionedException extends RuntimeException { public DeprovisionedException(String m) { super(m); } }

    class UnknownReferenceException extends RuntimeException { public UnknownReferenceException(String m) { super(m); } }
}
