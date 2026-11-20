package com.opeshealth.patient_access.application.mobile;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Port: patient_access.patient_emergency_contact and the patient's date of birth columns (tenant-bound transaction, forced RLS). */
public interface EmergencyContactRepository {
    record Contact(String id, String patientId, String facilityId, String fullName, String phone, String relationship, boolean primary, Instant createdAt,
                   String createdBy, long version) {}
    record DateOfBirth(LocalDate date, boolean approximate) {}

    List<Contact> active(String tenantId, String patientId);
    Optional<Contact> find(String tenantId, String patientId, String id);
    void insert(String tenantId, Contact c);
    boolean remove(String tenantId, String id, String actor, Instant at, long expectedVersion);
    /** Clears the primary flag of the patient's other active contacts (one primary at most). */
    void clearPrimary(String tenantId, String patientId);
    Optional<DateOfBirth> dateOfBirth(String tenantId, String patientId);
    /** Sets the date of birth and age, bumping the patient version; false when the version moved. */
    boolean setDateOfBirth(String tenantId, String patientId, DateOfBirth dob, int ageYears, long expectedVersion);
}
