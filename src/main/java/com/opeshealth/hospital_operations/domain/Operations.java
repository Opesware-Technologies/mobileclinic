package com.opeshealth.hospital_operations.domain;

import java.time.Instant;

/** Hospital resources and their bookings (ports bookResource, offlineSqlEngine.ts:3209; differences in D44). */
public final class Operations {
    private Operations() {}

    public static class OperationsValidationException extends RuntimeException {
        public OperationsValidationException(String m) { super(m); }
    }

    private static void req(String v, String what) { if (v == null || v.isBlank()) throw new OperationsValidationException(what + " is required"); }

    public enum Category { ROOM, EQUIPMENT, VEHICLE;
        public String db() { return name().toLowerCase(); }
        public static Category fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum ResourceStatus { AVAILABLE, MAINTENANCE, OUT_OF_SERVICE;
        public String db() { return name().toLowerCase(); }
        public static ResourceStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Resource(String id, String facilityId, String name, Category category, String description, ResourceStatus status, String location, String createdByActor, Instant createdAt, long version) {
        public Resource {
            req(name, "name");
            if (category == null) throw new OperationsValidationException("category is required");
            if (status == null) status = ResourceStatus.AVAILABLE;
            if (description == null) description = "";
            if (location == null) location = "";
        }
    }

    public enum BookingStatus { CONFIRMED, PENDING, CANCELLED;
        public String db() { return name().toLowerCase(); }
        public static BookingStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Booking(String id, String facilityId, String resourceId, String purpose, String patientId, Instant startTime, Instant endTime, String bookedByActor, BookingStatus status, String cancelReason,
                          Instant createdAt, long version) {
        public Booking {
            req(purpose, "purpose");
            if (startTime == null || endTime == null) throw new OperationsValidationException("start and end time are required");
            if (!endTime.isAfter(startTime)) throw new OperationsValidationException("the end time must be after the start time");   // TypeScript accepted any pair
        }

        /** True when the two half-open intervals [start, end) share any time. A booking that ends exactly when another starts does not overlap. */
        public boolean overlaps(Instant otherStart, Instant otherEnd) { return startTime.isBefore(otherEnd) && otherStart.isBefore(endTime); }

        public Booking cancelled(String reason, Instant now) {
            if (status == BookingStatus.CANCELLED) throw new OperationsValidationException("the booking is already cancelled");
            if (!endTime.isAfter(now)) throw new OperationsValidationException("a booking that has already ended cannot be cancelled");
            req(reason, "cancel reason");
            return new Booking(id, facilityId, resourceId, purpose, patientId, startTime, endTime, bookedByActor, BookingStatus.CANCELLED, reason.trim(), createdAt, version);
        }
    }
}
