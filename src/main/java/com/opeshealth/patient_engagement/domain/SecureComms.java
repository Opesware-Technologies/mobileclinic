package com.opeshealth.patient_engagement.domain;

import java.time.Instant;

/** Module 74 value types. Nothing here is sent externally; these are records of what staff entered or did. */
public final class SecureComms {
    private SecureComms() {}

    /** A clinic-entered on-call line: who covers which role from when to when. The platform never invents or infers schedules. */
    public record OnCall(String id, String facilityId, String roleLabel, String staffActor, String staffName, String contactNote, Instant startsAt, Instant endsAt, String recordedBy, Instant recordedAt, String retiredBy, Instant retiredAt) {
        public boolean active() { return retiredAt == null; }
    }

    public record Member(String actorId, String displayName) {}

    /** A group thread. Its messages are rows of the existing staff chat under {@link #channelId()}. */
    public record CommThread(String id, String facilityId, String title, String channelId, String createdBy, Instant createdAt, String closedBy, Instant closedAt, int version) {
        public boolean open() { return closedAt == null; }
    }

    /** A record that a person was paged. {@code ackAt == null} means not acknowledged (yet). A re-page after no acknowledgement is a new record pointing at the earlier one. */
    public record Escalation(String id, String facilityId, String threadId, String onCallEntryId, String escalatedFrom, String subject, String pagedActor, String pagedName, String pagedBy, Instant pagedAt,
                             String ackBy, Instant ackAt, String ackNote, int version) {
        public boolean acknowledged() { return ackAt != null; }
    }
}
