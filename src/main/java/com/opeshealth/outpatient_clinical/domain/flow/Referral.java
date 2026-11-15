package com.opeshealth.outpatient_clinical.domain.flow;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Module 7 outbound referral (D1310). Statuses are the blueprint closed loop only: created -> sent -> accepted -> seen -> counter-referred -> closed.
 * Reason and counter-referral text are clinician-authored; the platform generates no clinical wording.
 */
public record Referral(String id, String sendingFacilityId, String patientId, String externalPhysicianId, String destinationFacilityName, CareLevel careLevel, String reasonText,
                       boolean transportRequired, String transportDetails, Status status, String counterSummary, String counterBy, Instant counterAt, String createdBy,
                       Instant createdAt, Instant updatedAt, long version, List<Event> history) {

    public enum Status {
        CREATED, SENT, ACCEPTED, SEEN, COUNTER_REFERRED, CLOSED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String v) { return Appointment.parse(values(), v); }
    }

    public enum CareLevel { PRIMARY, SECONDARY, TERTIARY; public String db() { return name().toLowerCase(); } public static CareLevel fromDb(String v) { return Appointment.parse(values(), v); } }

    public enum Action {
        SEND, ACCEPT, SEEN, CLOSE;
        public String db() { return name().toLowerCase(); }
        public static Action fromDb(String v) { return Appointment.parse(values(), v); }
        /** Strictly linear loop; the counter-referral step has its own endpoint because it carries text. */
        public Optional<Status> from(Status s) {
            return switch (this) {
                case SEND -> s == Status.CREATED ? Optional.of(Status.SENT) : Optional.empty();
                case ACCEPT -> s == Status.SENT ? Optional.of(Status.ACCEPTED) : Optional.empty();
                case SEEN -> s == Status.ACCEPTED ? Optional.of(Status.SEEN) : Optional.empty();
                case CLOSE -> s == Status.COUNTER_REFERRED ? Optional.of(Status.CLOSED) : Optional.empty();
            };
        }
    }

    public static boolean canCounterRefer(Status s) { return s == Status.SEEN; }

    public record Event(int seq, String fromStatus, String toStatus, String actorId, Instant at, String note) {}

    public Referral moved(Status to, Instant at) {
        return new Referral(id, sendingFacilityId, patientId, externalPhysicianId, destinationFacilityName, careLevel, reasonText, transportRequired, transportDetails, to, counterSummary, counterBy, counterAt,
                createdBy, createdAt, at, version + 1, history);
    }

    public Referral counterReferred(String summary, String by, Instant at) {
        return new Referral(id, sendingFacilityId, patientId, externalPhysicianId, destinationFacilityName, careLevel, reasonText, transportRequired, transportDetails, Status.COUNTER_REFERRED, summary, by, at,
                createdBy, createdAt, at, version + 1, history);
    }

    public Referral withHistory(List<Event> h) {
        return new Referral(id, sendingFacilityId, patientId, externalPhysicianId, destinationFacilityName, careLevel, reasonText, transportRequired, transportDetails, status, counterSummary, counterBy, counterAt,
                createdBy, createdAt, updatedAt, version, List.copyOf(h));
    }
}
