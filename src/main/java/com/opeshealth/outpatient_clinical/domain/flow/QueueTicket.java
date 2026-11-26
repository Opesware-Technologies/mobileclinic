package com.opeshealth.outpatient_clinical.domain.flow;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Module 3 queue ticket (D1306). Blueprint flow: check-in -> ticket -> queue per service point -> called -> served -> routed to next point -> exit.
 * The wait at a stop is derived (called - entered), never stored; any target is a clinic setting.
 */
public record QueueTicket(String id, String facilityId, String patientId, String appointmentId, String tokenLabel, String servicePointCode, Status status, Instant checkedInAt,
                          Instant exitedAt, String exitReason, String createdBy, Instant updatedAt, long version, List<Movement> movements, String assignedClinicianId) {

    public QueueTicket(String id, String facilityId, String patientId, String appointmentId, String tokenLabel, String servicePointCode, Status status, Instant checkedInAt,
                       Instant exitedAt, String exitReason, String createdBy, Instant updatedAt, long version, List<Movement> movements) {
        this(id, facilityId, patientId, appointmentId, tokenLabel, servicePointCode, status, checkedInAt, exitedAt, exitReason, createdBy, updatedAt, version, movements, null);
    }

    public enum Status { WAITING, CALLED, SERVED, EXITED; public String db() { return name().toLowerCase(); } public static Status fromDb(String v) { return Appointment.parse(values(), v); } }

    public enum Action {
        CALL, SERVE, ROUTE, EXIT;
        public String db() { return name().toLowerCase(); }
        public static Action fromDb(String v) { return Appointment.parse(values(), v); }
        public Optional<Status> from(Status s) {
            return switch (this) {
                case CALL -> s == Status.WAITING ? Optional.of(Status.CALLED) : Optional.empty();
                case SERVE -> s == Status.CALLED ? Optional.of(Status.SERVED) : Optional.empty();
                case ROUTE -> s == Status.SERVED ? Optional.of(Status.WAITING) : Optional.empty();   // back to waiting at the next service point
                case EXIT -> s != Status.EXITED ? Optional.of(Status.EXITED) : Optional.empty();
            };
        }
    }

    /** One stop on the location trail. */
    public record Movement(int seq, String servicePointCode, Instant enteredAt, Instant calledAt, Instant servedAt, Instant leftAt) {
        /** Minutes waited before being called, or (still waiting) until {@code now}. */
        public long waitMinutes(Instant now) { return java.time.Duration.between(enteredAt, calledAt != null ? calledAt : (leftAt != null ? leftAt : now)).toMinutes(); }
    }

    public QueueTicket withMovements(List<Movement> m) {
        return new QueueTicket(id, facilityId, patientId, appointmentId, tokenLabel, servicePointCode, status, checkedInAt, exitedAt, exitReason, createdBy, updatedAt, version, List.copyOf(m), assignedClinicianId);
    }
}
