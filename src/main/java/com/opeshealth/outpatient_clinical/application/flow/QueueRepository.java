package com.opeshealth.outpatient_clinical.application.flow;

import com.opeshealth.outpatient_clinical.domain.flow.QueueTicket;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.ServicePoint;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface QueueRepository {
    record Filter(String facilityId, String servicePointCode, QueueTicket.Status status, String patientId) {}
    record Page(List<QueueTicket> items, String nextCursor) {}
    record Count(String servicePointCode, String status, long count) {}

    Optional<ServicePoint> findServicePoint(String tenantId, String code);
    List<ServicePoint> servicePoints(String tenantId);
    void insertServicePoint(String tenantId, ServicePoint p);
    boolean updateServicePoint(String tenantId, ServicePoint p, long expected);

    /** Next token number for the facility, service point and local day (atomic upsert). */
    int nextToken(String tenantId, String facilityId, String servicePointCode, LocalDate day);

    void insert(String tenantId, QueueTicket t);
    Optional<QueueTicket> find(String tenantId, String id);   // with movements
    boolean update(String tenantId, QueueTicket t, long expected);
    void insertMovement(String tenantId, String ticketId, QueueTicket.Movement m);
    void updateMovement(String tenantId, String ticketId, QueueTicket.Movement m);
    Page page(String tenantId, Filter f, Set<String> facilityScope, String cursor, int limit);
    List<QueueTicket> board(String tenantId, String facilityId, String servicePointCode);   // waiting and called, oldest first
    List<Count> counts(String tenantId, Set<String> facilityScope);
}
