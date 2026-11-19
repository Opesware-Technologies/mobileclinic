package com.opeshealth.outpatient_clinical.application.flow;

import com.opeshealth.outpatient_clinical.domain.flow.Appointment;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.VisitType;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.WaitlistEntry;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface SchedulingRepository {
    record Filter(String patientId, String providerId, String roomId, Appointment.Status status, Instant from, Instant to, String facilityId) {}
    record Page<T>(List<T> items, String nextCursor) {}

    Optional<VisitType> findVisitType(String tenantId, String code);
    List<VisitType> visitTypes(String tenantId);
    void insertVisitType(String tenantId, VisitType v);
    boolean updateVisitType(String tenantId, VisitType v, long expected);

    /** Serialises concurrent bookings for one provider or room (transaction-scoped lock). */
    void lock(String tenantId, String resourceKind, String resourceId);
    /** Slot-holding appointments overlapping [start, end) for the provider (kind "provider") or room (kind "room"). */
    int countOverlapping(String tenantId, String resourceKind, String resourceId, Instant start, Instant end, String excludeId);

    void insert(String tenantId, Appointment a);
    Optional<Appointment> find(String tenantId, String id);
    /** The patient has a checked-in visit or an encounter at the facility. */
    boolean patientSeenAt(String tenantId, String patientId, String facilityId);
    boolean update(String tenantId, Appointment a, long expected);
    Page<Appointment> page(String tenantId, Filter f, Set<String> facilityScope, String cursor, int limit);
    List<Appointment> bySeries(String tenantId, String seriesId);

    void insertWaitlist(String tenantId, WaitlistEntry w);
    Optional<WaitlistEntry> findWaitlist(String tenantId, String id);
    boolean updateWaitlist(String tenantId, WaitlistEntry w, long expected);
    Page<WaitlistEntry> waitlist(String tenantId, WaitlistEntry.Status status, Set<String> facilityScope, String cursor, int limit);
}
