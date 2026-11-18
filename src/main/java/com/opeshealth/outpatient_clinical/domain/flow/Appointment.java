package com.opeshealth.outpatient_clinical.domain.flow;

import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;

/**
 * Module 2 appointment (D1301). Status flow is the blueprint workflow only: request -> confirm -> check-in, or no-show -> reschedule or cancel.
 * Nothing clinical is stored; provider and room are opaque ids.
 */
public record Appointment(String id, String facilityId, String patientId, String visitTypeCode, String providerId, String roomId, Instant startsAt, Instant endsAt,
                          Status status, Channel channel, String seriesId, String rescheduledTo, String statusReason, String createdBy, Instant createdAt, Instant updatedAt, long version) {

    public enum Status {
        REQUESTED, CONFIRMED, CHECKED_IN, NO_SHOW, CANCELLED, RESCHEDULED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String v) { return parse(values(), v); }
        /** Statuses that hold the provider's/room's slot. */
        public boolean holdsSlot() { return this == REQUESTED || this == CONFIRMED || this == CHECKED_IN; }
    }

    public enum Channel { DESK, PHONE, PORTAL; public String db() { return name().toLowerCase(); } public static Channel fromDb(String v) { return parse(values(), v); } }

    public enum Action {
        CONFIRM, CHECK_IN, NO_SHOW, CANCEL;
        public String db() { return name().toLowerCase(); }
        public static Action fromDb(String v) { return parse(values(), v); }
        /** Target status, or empty when the action is not allowed from {@code from}. */
        public Optional<Status> from(Status from) {
            return switch (this) {
                case CONFIRM -> from == Status.REQUESTED ? Optional.of(Status.CONFIRMED) : Optional.empty();
                case CHECK_IN -> from == Status.CONFIRMED ? Optional.of(Status.CHECKED_IN) : Optional.empty();
                case NO_SHOW -> from == Status.CONFIRMED ? Optional.of(Status.NO_SHOW) : Optional.empty();
                case CANCEL -> from == Status.REQUESTED || from == Status.CONFIRMED || from == Status.NO_SHOW ? Optional.of(Status.CANCELLED) : Optional.empty();
            };
        }
    }

    /** Reschedule is allowed from requested, confirmed or no-show (blueprint: no-show -> reschedule or cancel). */
    public static boolean canReschedule(Status s) { return s == Status.REQUESTED || s == Status.CONFIRMED || s == Status.NO_SHOW; }

    public Appointment transition(Status to, String reason, Instant at) {
        return new Appointment(id, facilityId, patientId, visitTypeCode, providerId, roomId, startsAt, endsAt, to, channel, seriesId, rescheduledTo, reason, createdBy, createdAt, at, version + 1);
    }

    public Appointment rescheduledTo(String newId, Instant at) {
        return new Appointment(id, facilityId, patientId, visitTypeCode, providerId, roomId, startsAt, endsAt, Status.RESCHEDULED, channel, seriesId, newId, statusReason, createdBy, createdAt, at, version + 1);
    }

    static <E extends Enum<E>> E parse(E[] values, String v) {
        return Arrays.stream(values).filter(e -> e.name().equalsIgnoreCase(v)).findFirst().orElseThrow(() -> new IllegalArgumentException("unknown value " + v));
    }
}
