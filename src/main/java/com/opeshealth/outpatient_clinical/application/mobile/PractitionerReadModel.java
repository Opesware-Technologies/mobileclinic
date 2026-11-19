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

    record LabResultRef(String id, String facilityId, String patientId, String status, boolean hasCritical, long version) {}
    Optional<LabResultRef> labOrder(String tenantId, String labOrderId);

    record Acknowledgement(String id, String labOrderId, long orderVersion, String facilityId, String patientId, String acknowledgedBy, Instant acknowledgedAt, String note) {}
    Optional<Acknowledgement> acknowledgement(String tenantId, String id);
    boolean acknowledged(String tenantId, String labOrderId, long orderVersion, String actor);
    void insertAcknowledgement(String tenantId, Acknowledgement a);
    List<Acknowledgement> acknowledgements(String tenantId, String labOrderId);
}
