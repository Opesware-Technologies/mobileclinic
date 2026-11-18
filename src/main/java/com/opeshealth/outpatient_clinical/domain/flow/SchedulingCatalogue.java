package com.opeshealth.outpatient_clinical.domain.flow;

import java.time.Instant;

/** Clinic-authored catalogue rows for modules 2, 3 and 7 (D1302, D1307, D1311). Never seeded. */
public final class SchedulingCatalogue {
    private SchedulingCatalogue() {}

    public record VisitType(String code, String nameEn, String nameFr, String colour, Integer defaultMinutes, boolean active, String createdBy, Instant createdAt, Instant updatedAt, long version) {}

    public record WaitlistEntry(String id, String facilityId, String patientId, String visitTypeCode, String providerId, Instant earliestAt, Instant latestAt, Status status,
                                String appointmentId, String createdBy, Instant createdAt, Instant updatedAt, long version) {
        public enum Status { WAITING, BOOKED, CANCELLED; public String db() { return name().toLowerCase(); } public static Status fromDb(String v) { return Appointment.parse(values(), v); } }
    }

    public record ServicePoint(String code, String nameEn, String nameFr, boolean active, String createdBy, Instant createdAt, Instant updatedAt, long version) {}

    public record ExternalPhysician(String id, String displayName, String specialty, String organisation, String phone, String email, boolean active, String createdBy,
                                    Instant createdAt, Instant updatedAt, long version) {}
}
