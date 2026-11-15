package com.opeshealth.inpatient_acute.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port for the W3 inpatient controls (D1062-D1068); every method runs inside the service's tenant-scoped transaction. */
public interface W3InpatientRepository {
    record WardRow(String id, String name, int capacity, List<String> bedLabels) {}
    record Census(String id, String facilityId, String reference, String snapshotJson, String snapshotHash, String signedBy, Instant signedAt) {}
    record Transfer(String id, String admissionId, String fromWardId, String fromBedId, String toWardId, String toBedId, String reason, String by, Instant at) {}
    record Reservation(String id, String facilityId, String bedId, String patientId, String reason, String reservedBy, Instant reservedAt, Instant expiresAt, String status, Instant closedAt, String closedBy, long version) {}
    record Discharge(String admissionId, String diagnosis, String course, String medicationReconciliation, String procedures, String condition, String followUp, String referrals, String alerts, String signedBy, Instant signedAt) {}

    /** Serialises concurrent admissions of one patient (the check "one active admission" and the insert are then atomic). */
    void lockPatient(String tenantId, String patientId);
    Optional<String> activeAdmissionOf(String tenantId, String patientId);
    int activeAdmissionCount(String tenantId, String patientId);
    int maxActivePerPatient(String tenantId, String facilityId);
    void setMaxActivePerPatient(String tenantId, String facilityId, int max, String by, Instant at);
    int activeAdmissionsInWard(String tenantId, String wardId);
    int bedsInWard(String tenantId, String wardId);
    boolean moveAdmission(String tenantId, String admissionId, String wardId, String bedId, long expectedVersion);

    List<WardRow> wardRows(String tenantId, String facilityId);
    void insertCensus(String tenantId, Census c);
    Optional<Census> latestCensus(String tenantId, String facilityId);

    void insertTransfer(String tenantId, String facilityId, Transfer t);
    List<Transfer> transfers(String tenantId, String admissionId);

    void insertReservation(String tenantId, Reservation r);
    Optional<Reservation> findReservation(String tenantId, String id, boolean forUpdate);
    Optional<Reservation> activeReservationOfBed(String tenantId, String bedId, boolean forUpdate);
    boolean closeReservation(String tenantId, String id, String status, String by, Instant at, long expectedVersion);
    List<Reservation> lapsedReservations(String tenantId, Instant now, Set<String> facilityScope);
    List<Reservation> reservations(String tenantId, boolean activeOnly, Set<String> facilityScope);

    void insertDischarge(String tenantId, String facilityId, Discharge d);
    Optional<Discharge> findDischarge(String tenantId, String admissionId);
}
