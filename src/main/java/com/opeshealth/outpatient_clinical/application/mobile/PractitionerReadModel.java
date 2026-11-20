package com.opeshealth.outpatient_clinical.application.mobile;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Port: read-only counts and lookups the mobile practitioner screens need across the clinical schemas (queue, worklists, eMAR, lab). Implementations run inside the
 * caller's tenant-bound transaction (forced RLS) and put the tenant in every predicate. Only counts and ids leave it: no names, results or notes.
 */
public interface PractitionerReadModel {
    /** facilityIds: the facility scope (may contain "*"); rows with no facility (organisation-wide) are included unless a single facility filter is given. */
    record Scope(Set<String> facilityIds, boolean single) {}

    long queueTickets(String tenantId, Scope s, String status);
    long openWorklist(String tenantId, Scope s, String queue, Set<String> priorities);
    /** The clinic's eMAR administration window in minutes (orders_medication.emar_config), empty when the clinic has not configured one. */
    Optional<Integer> emarWindowMinutes(String tenantId);
    /** Scheduled (not yet given/held/refused/omitted) doses with scheduled_at in [from, to). Either bound may be null (open). */
    long scheduledDoses(String tenantId, Scope s, Instant from, Instant to);
    long labOrders(String tenantId, Scope s, Set<String> statuses, Set<String> urgencies);
    long criticalResultsUnacknowledged(String tenantId, Scope s);
    long unsignedInboxTasks(String tenantId, Scope s, String assignedClinician);

    record LabResultRef(String id, String facilityId, String patientId, String status, boolean hasCritical, long version, String orderingActor, Instant releasedAt,
                        String testName, String accessionNumber) {}
    Optional<LabResultRef> labOrder(String tenantId, String labOrderId);

    record Acknowledgement(String id, String labOrderId, long orderVersion, String facilityId, String patientId, String acknowledgedBy, Instant acknowledgedAt, String note, String actingAs) {}
    Optional<Acknowledgement> acknowledgement(String tenantId, String id);
    boolean acknowledged(String tenantId, String labOrderId, long orderVersion, String actor);
    void insertAcknowledgement(String tenantId, Acknowledgement a);
    List<Acknowledgement> acknowledgements(String tenantId, String labOrderId);

    // ---- closed loop (C-12) ------------------------------------------------------------------------------------------------------
    record Cover(String id, String principal, String coverActor, String kind, Instant validFrom, Instant validTo, String createdBy, Instant createdAt, String endedBy,
                 Instant endedAt, long version) {
        public boolean activeAt(Instant at) { return endedAt == null && !validFrom.isAfter(at) && (validTo == null || validTo.isAfter(at)); }
    }
    /** Covers of {@code principal} active at {@code at}. */
    List<Cover> activeCovers(String tenantId, String principal, Instant at);
    Optional<Cover> cover(String tenantId, String id);
    /** actor null = every cover (admin); else covers where the actor is principal or cover. Newest first. */
    List<Cover> covers(String tenantId, String actor, int limit);
    void insertCover(String tenantId, Cover c);
    boolean endCover(String tenantId, String id, String actor, Instant at, long expectedVersion);

    record EscalationSetting(int criticalAckMinutes, String escalateToActor, boolean active, String updatedBy, Instant updatedAt, long version) {}
    Optional<EscalationSetting> escalationSetting(String tenantId);
    void insertEscalationSetting(String tenantId, EscalationSetting s);
    boolean updateEscalationSetting(String tenantId, EscalationSetting s, long expectedVersion);

    /** A released result due for routing: the order at its current version. */
    record Due(String labOrderId, long orderVersion, String facilityId, String orderingActor, Instant releasedAt) {}
    /** Completed results, any criticality, not acknowledged at the current version, whose orderer has a cover active now that started at or before release and has
     *  not yet been routed (level 0) to that cover. Returns (due, coverActor) pairs. */
    List<java.util.Map.Entry<Due, String>> dueCoverRouting(String tenantId, Instant now, int limit);
    /** Completed CRITICAL results released at or before {@code releasedBefore}, not acknowledged at the current version and not yet escalated (level 1). */
    List<Due> dueCriticalEscalation(String tenantId, Instant releasedBefore, int limit);
    /** True when inserted (one row per order version, level and recipient). */
    boolean insertRouting(String tenantId, Due d, int level, String recipient, Instant at);
    record Routing(long orderVersion, int level, String recipient, Instant routedAt) {}
    List<Routing> routings(String tenantId, String labOrderId);

    /** The lab's critical-result communication log (diagnostics.lab_critical_escalation), read-only. */
    record Communication(String id, int resultVersionNo, String recordedBy, String calledPersonName, String calledPersonRole, String method, Instant calledAt,
                         boolean readBackConfirmed, Instant recordedAt) {}
    List<Communication> communications(String tenantId, String labOrderId);
}
