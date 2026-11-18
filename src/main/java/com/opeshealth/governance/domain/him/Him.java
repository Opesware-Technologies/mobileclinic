package com.opeshealth.governance.domain.him;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Module 79 chart tracking and retention (verification required, from memory: ISO 15489-1:2016). A chart is filed, checked out and in, and may be destroyed only after its retention due date
 * (closure date + the clinic-configured years of its record class). No period is built in.
 */
public final class Him {
    private Him() {}

    public enum Status { FILED, CHECKED_OUT, DESTROYED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public record Rule(String recordClass, String labelEn, String labelFr, int retentionYears, String authorityRef, boolean active, String updatedBy, Instant updatedAt, long version) {}

    public record Chart(String id, String facilityId, String patientId, String recordClass, LocalDate closedOn, LocalDate retentionDue, long ruleVersion, String location, Status status, Instant destroyedAt,
                        String destroyedBy, String authorisedBy, String certificateRef, String createdBy, Instant createdAt, Instant updatedAt, long version) {}

    public record Movement(String id, String chartId, String movement, String party, String reason, String movedBy, Instant movedAt) {}
}
