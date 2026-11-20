package com.opeshealth.workforce.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

/**
 * Staff self-service on the roster (V60590): the tenant's settings, clock in/out, swap and cover requests, time-off requests and unavailable days.
 * Nothing here invents a threshold: a grace period, reminder lead time or clock-in window that the tenant did not set is null and its feature is off.
 */
public final class SelfService {
    private SelfService() {}

    public static class SelfServiceValidationException extends RuntimeException {
        public SelfServiceValidationException(String m) { super(m); }
    }

    /** Absent row = {@link #OFF}. Minutes: null = not configured. */
    public record Config(boolean clockEnabled, Integer clockInOpensMinutes, Integer lateGraceMinutes, Integer earlyLeaveGraceMinutes, Integer reminderLeadMinutes, String updatedBy, Instant updatedAt, long version) {
        public static final Config OFF = new Config(false, null, null, null, null, null, null, 0);

        public Config {
            range(clockInOpensMinutes, 0, 1440, "clockInOpensMinutes");
            range(lateGraceMinutes, 0, 720, "lateGraceMinutes");
            range(earlyLeaveGraceMinutes, 0, 720, "earlyLeaveGraceMinutes");
            range(reminderLeadMinutes, 1, 10080, "reminderLeadMinutes");
        }

        private static void range(Integer v, int min, int max, String what) {
            if (v != null && (v < min || v > max)) throw new SelfServiceValidationException(what + " must be between " + min + " and " + max + " (or null = off)");
        }
    }

    public record Attendance(String shiftId, String actorId, Instant clockInDeviceAt, Instant clockInServerAt, Instant clockOutDeviceAt, Instant clockOutServerAt, long version) {}

    /** Late / early-leave flags from the SERVER times; null when the tenant set no grace period or the event has not happened. */
    public record Flags(Boolean late, Integer lateMinutes, Boolean earlyLeave, Integer earlyLeaveMinutes) {
        public static Flags of(Config c, Instant start, Instant end, Attendance a) {
            Boolean late = null, early = null;
            Integer lm = null, em = null;
            if (a != null && c.lateGraceMinutes() != null) {
                long m = Duration.between(start, a.clockInServerAt()).toMinutes();
                late = m > c.lateGraceMinutes();
                lm = late ? (int) m : 0;
            }
            if (a != null && a.clockOutServerAt() != null && c.earlyLeaveGraceMinutes() != null) {
                long m = Duration.between(a.clockOutServerAt(), end).toMinutes();
                early = m > c.earlyLeaveGraceMinutes();
                em = early ? (int) m : 0;
            }
            return new Flags(late, lm, early, em);
        }
    }

    public static final Set<String> SWAP_KINDS = Set.of("swap", "cover");
    public static final Set<String> SWAP_STATUSES = Set.of("pending_colleague", "pending_approval", "approved", "rejected", "declined", "cancelled");

    public record SwapRequest(String id, String facilityId, String kind, String requesterShiftId, String requesterUserId, String requestedByActor, String requesterName, String targetUserId, String targetUserName,
                              String targetShiftId, String reason, String status, String respondedByActor, Instant respondedAt, String decidedByActor, Instant decidedAt, String decisionNote, Instant createdAt, long version) {
        public boolean open() { return status.equals("pending_colleague") || status.equals("pending_approval"); }

        public SwapRequest with(String nextStatus, String responder, Instant respondedAt, String decider, Instant decidedAt, String note) {
            return new SwapRequest(id, facilityId, kind, requesterShiftId, requesterUserId, requestedByActor, requesterName, targetUserId, targetUserName, targetShiftId, reason, nextStatus,
                    responder, respondedAt, decider, decidedAt, note, createdAt, version);
        }
    }

    public static final Set<String> TIME_OFF_STATUSES = Set.of("pending", "approved", "rejected", "cancelled");

    public record TimeOff(String id, String facilityId, String requestedByActor, String requesterName, LocalDate startDate, LocalDate endDate, String reason, String status, String decidedByActor, Instant decidedAt,
                          String decisionNote, Instant createdAt, long version) {
        public TimeOff {
            if (startDate == null || endDate == null) throw new SelfServiceValidationException("startDate and endDate are required");
            if (endDate.isBefore(startDate)) throw new SelfServiceValidationException("endDate must not be before startDate");
            if (endDate.toEpochDay() - startDate.toEpochDay() > 366) throw new SelfServiceValidationException("a request covers at most 366 days");
            if (reason != null && reason.length() > 500) throw new SelfServiceValidationException("reason is limited to 500 characters");
        }
    }

    public record Unavailability(String id, String facilityId, String actorId, String actorName, LocalDate day, String note, String status, Instant createdAt, Instant withdrawnAt, long version) {
        public Unavailability {
            if (day == null) throw new SelfServiceValidationException("day is required");
            if (note != null && note.length() > 300) throw new SelfServiceValidationException("note is limited to 300 characters");
        }
    }
}
