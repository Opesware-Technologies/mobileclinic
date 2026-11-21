package com.opeshealth.workforce.domain;

import java.time.Instant;

/**
 * Staff shifts. Ports StaffShift/createShift (types/index.ts:293, offlineSqlEngine.ts:3225). TypeScript only ever creates a shift as 'scheduled'; the seed data also holds active, completed and absent.
 * The transitions below are the minimum those states imply (D45): scheduled->active, scheduled->absent, active->completed, active->absent. No other change is allowed; the schedule itself is immutable.
 */
public final class Shifts {
    private Shifts() {}

    public static class ShiftValidationException extends RuntimeException {
        public ShiftValidationException(String m) { super(m); }
    }

    public enum ShiftStatus {
        SCHEDULED, ACTIVE, COMPLETED, ABSENT,
        /** V60590: the shift went to a colleague through an approved swap or cover request (kept, frees the slot; the colleague gets a new shift). */
        REASSIGNED;
        public String db() { return name().toLowerCase(); }
        public static ShiftStatus fromDb(String s) { return valueOf(s.toUpperCase()); }

        public boolean canMoveTo(ShiftStatus next) {
            return switch (this) {
                case SCHEDULED -> next == ACTIVE || next == ABSENT || next == REASSIGNED;
                case ACTIVE -> next == COMPLETED || next == ABSENT;
                case COMPLETED, ABSENT, REASSIGNED -> false;
            };
        }
    }

    private static String req(String v, String what) {
        if (v == null || v.isBlank()) throw new ShiftValidationException(what + " is required");
        return v.trim();
    }

    public record Shift(String id, String facilityId, String userId, String userName, Instant startTime, Instant endTime, String role, String assignedArea, ShiftStatus status, String createdByActor, Instant createdAt, long version) {
        public Shift {
            userId = req(userId, "userId");
            userName = req(userName, "userName");
            role = req(role, "role");
            assignedArea = req(assignedArea, "assignedArea");
            if (startTime == null || endTime == null) throw new ShiftValidationException("startTime and endTime are required");
            if (!endTime.isAfter(startTime)) throw new ShiftValidationException("endTime must be after startTime");
            if (status == null) status = ShiftStatus.SCHEDULED;
        }

        public Shift moveTo(ShiftStatus next) {
            if (!status.canMoveTo(next)) throw new ShiftValidationException("a " + status.db() + " shift cannot become " + next.db());
            return new Shift(id, facilityId, userId, userName, startTime, endTime, role, assignedArea, next, createdByActor, createdAt, version);
        }
    }
}
