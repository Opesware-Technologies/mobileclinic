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

    /**
     * The clinic's critical-result escalation ladder (all minutes are the clinic's choice; nothing is shipped). escalateToRole: the on-call holders of that role at the
     * result's facility when no escalateToActor is named. nextLevelDelayMinutes null = 0 ("verification required" default: the next level is alerted in the same run,
     * after the owner re-alert). chargeActor + chargeDelayMinutes: optional third level.
     */
    record EscalationSetting(int criticalAckMinutes, String escalateToActor, boolean active, String updatedBy, Instant updatedAt, long version, String escalateToRole,
                             Integer nextLevelDelayMinutes, String chargeActor, Integer chargeDelayMinutes) {
        public EscalationSetting(int criticalAckMinutes, String escalateToActor, boolean active, String updatedBy, Instant updatedAt, long version) {
            this(criticalAckMinutes, escalateToActor, active, updatedBy, updatedAt, version, null, null, null, null);
        }
        public int nextLevelMinutes() { return criticalAckMinutes + (nextLevelDelayMinutes == null ? 0 : nextLevelDelayMinutes); }
    }
    Optional<EscalationSetting> escalationSetting(String tenantId);
    void insertEscalationSetting(String tenantId, EscalationSetting s);
    boolean updateEscalationSetting(String tenantId, EscalationSetting s, long expectedVersion);

    /** A released result due for routing: the order at its current version. */
    record Due(String labOrderId, long orderVersion, String facilityId, String orderingActor, Instant releasedAt) {}
    /** Completed results, any criticality, not acknowledged at the current version, whose orderer has a cover active now that started at or before release and has
     *  not yet been routed (level 0) to that cover. Returns (due, coverActor) pairs. */
    List<java.util.Map.Entry<Due, String>> dueCoverRouting(String tenantId, Instant now, int limit);
    /** Escalation levels on result_routing: 0 cover routing, 1 next level, 2 charge person, 3 owner re-alert. */
    int LEVEL_COVER = 0, LEVEL_NEXT = 1, LEVEL_CHARGE = 2, LEVEL_OWNER_REALERT = 3;
    /** Completed CRITICAL results released at or before {@code releasedBefore}, not acknowledged at the current version and with no routing at {@code level} yet. */
    List<Due> dueCriticalEscalation(String tenantId, Instant releasedBefore, int level, int limit);
    /** Multi-instance guard: locks the tenant's escalation-setting row FOR UPDATE SKIP LOCKED in the caller's transaction; false when another instance holds it. */
    boolean lockEscalationRun(String tenantId);
    /** On-call holders of {@code role} at the facility: active members holding the role who have a scheduled/active roster shift covering {@code at};
     *  when nobody is rostered, every active holder of the role at the facility (bounded). */
    List<String> onCall(String tenantId, String role, String facilityId, Instant at);
    /** True when inserted (one row per order version, level and recipient). */
    boolean insertRouting(String tenantId, Due d, int level, String recipient, Instant at);
    record Routing(long orderVersion, int level, String recipient, Instant routedAt) {}
    List<Routing> routings(String tenantId, String labOrderId);

    /** The lab's critical-result communication log (diagnostics.lab_critical_escalation), read-only. */
    record Communication(String id, int resultVersionNo, String recordedBy, String calledPersonName, String calledPersonRole, String method, Instant calledAt,
                         boolean readBackConfirmed, Instant recordedAt) {}
    List<Communication> communications(String tenantId, String labOrderId);

    // ---- NEWS2 alert window (alerting standard) --------------------------------------------------------------------------------
    record News2AlertSetting(int alertWindowMinutes, Integer observationIntervalMinutes, String updatedBy, Instant updatedAt, long version) {}
    Optional<News2AlertSetting> news2AlertSetting(String tenantId);
    void insertNews2AlertSetting(String tenantId, News2AlertSetting s);
    boolean updateNews2AlertSetting(String tenantId, News2AlertSetting s, long expectedVersion);
    /** The trigger codes the clinic configured as NEWS2 escalation levels (inpatient_acute.news2_escalation_level); empty = not configured. */
    Set<String> news2EscalationTriggers(String tenantId);
    /** Distinct admitted patients in scope whose latest computed NEWS2 observation is older than {@code observedBefore} (or who have none since admission). */
    long news2ObservationsDue(String tenantId, Scope s, Instant observedBefore);
    /** Distinct patients in scope with a computed NEWS2 observation since {@code since} whose trigger is one of {@code triggers}. */
    long news2Escalations(String tenantId, Scope s, Instant since, Set<String> triggers);

    // ---- radiographer / cashier tiles (existing data only) ---------------------------------------------------------------------
    /** Radiology studies in scope with one of {@code statuses}, ordered at or after {@code orderedFrom} when given. */
    long radiologyStudies(String tenantId, Scope s, Set<String> statuses, Instant orderedFrom);
    /** Mobile-money collections in scope with one of {@code statuses}, requested at or after {@code from} when given. */
    long paymentCollections(String tenantId, Scope s, Set<String> statuses, Instant from);
    /** Payments recorded in scope since {@code from}: [count, sum of amounts in minor units]. */
    long[] paymentsSince(String tenantId, Scope s, Instant from);

    // ---- pinned alert strip --------------------------------------------------------------------------------------------------------
    /** An open emergency/urgent item for the caller: ids only (no names, results or notes). */
    record AlertItem(String kind, String severity, String refType, String refId, String facilityId, Instant at) {}
    /** Critical results in scope, unacknowledged at the current version, that {@code actor} ordered or covers now. */
    List<AlertItem> criticalResultsAwaitingAck(String tenantId, Scope s, String actor, Instant now, int limit);
    /** NEWS2 escalation notifications routed to {@code actor} (platform staff feed, unread) since {@code since}. */
    List<AlertItem> news2EscalationsFor(String tenantId, Scope scope, String actor, Instant since, int limit);
    /** Active catalogue emergency broadcasts in scope whose audience includes one of {@code roles}. */
    List<AlertItem> activeEmergencyCodes(String tenantId, Scope s, Set<String> roles, int limit);
}
